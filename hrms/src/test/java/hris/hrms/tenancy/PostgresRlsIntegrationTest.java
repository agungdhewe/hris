package hris.hrms.tenancy;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration test skema Flyway, PostgreSQL 18 RLS, dan trigger/grant append-only {@code audit_log}
 * menggunakan Testcontainers PostgreSQL 18 dan user non-superuser {@code hrms_app} (NOBYPASSRLS).
 */
@Testcontainers(disabledWithoutDocker = true)
class PostgresRlsIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    @Test
    void shouldMigrateFlywayEnforceRlsAndProtectAuditLogWithNonSuperuser() throws Exception {
        DriverManagerDataSource adminDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(),
                POSTGRES.getPassword()
        );
        JdbcTemplate adminJdbc = new JdbcTemplate(adminDs);
        adminJdbc.execute("CREATE EXTENSION IF NOT EXISTS btree_gist");

        Flyway flyway = Flyway.configure()
                .dataSource(adminDs)
                .schemas("hrms", "public")
                .defaultSchema("hrms")
                .locations("filesystem:../shared-db/hrms/migrations")
                .load();
        var result = flyway.migrate();
        assertTrue(result.migrationsExecuted >= 3);

        // Jalankan bootstrap-roles.sql untuk membuat role least-privilege hrms_app (NOBYPASSRLS)
        adminJdbc.execute("CREATE SCHEMA IF NOT EXISTS ess");
        String bootstrapSql = Files.readString(Path.of("..", "shared-db", "bootstrap-roles.sql"))
                .replace(":\"db_name\"", "\"" + POSTGRES.getDatabaseName() + "\"")
                .replace(":'hrms_migrator_password'", "'test_hrms_mig'")
                .replace(":'ess_migrator_password'", "'test_ess_mig'")
                .replace(":'hrms_app_password'", "'test_hrms_pw'")
                .replace(":'ess_app_password'", "'test_ess_pw'");
        adminJdbc.execute(bootstrapSql);
        adminJdbc.execute("GRANT EXECUTE ON FUNCTION hrms.find_invitation_tenant_by_token_hash(CHAR) TO hrms_app");
        adminJdbc.execute("GRANT EXECUTE ON FUNCTION hrms.find_reset_token_tenant_by_hash(CHAR) TO hrms_app");

        Long tenantA = adminJdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TENANT_A', 'Tenant A') RETURNING id",
                Long.class
        );
        Long tenantB = adminJdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TENANT_B', 'Tenant B') RETURNING id",
                Long.class
        );

        // Gunakan koneksi non-superuser hrms_app untuk verifikasi RLS nyata
        DriverManagerDataSource appDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(),
                "hrms_app",
                "test_hrms_pw"
        );
        JdbcTemplate appJdbc = new JdbcTemplate(appDs);
        TransactionTemplate txTemplate = new TransactionTemplate(new JdbcTransactionManager(appDs));
        TenantRlsService rlsService = new TenantRlsService(appJdbc, txTemplate);

        rlsService.executeInTenantTransaction(tenantB, () -> {
            appJdbc.update(
                    "INSERT INTO hrms.company (tenant_id, company_code, name, company_type) VALUES (?, 'COMP_B', 'PT Beta', 'INTERNAL')",
                    tenantB
            );
            return null;
        });

        rlsService.executeInTenantTransaction(tenantA, () -> {
            assertEquals(String.valueOf(tenantA),
                    appJdbc.queryForObject("SELECT current_setting('app.tenant_id', true)", String.class));

            // RLS harus memblokir pembacaan company milik Tenant B
            Integer visibleFromA = appJdbc.queryForObject(
                    "SELECT count(*) FROM hrms.company WHERE company_code = 'COMP_B'",
                    Integer.class
            );
            assertEquals(0, visibleFromA);

            appJdbc.update(
                    """
                    INSERT INTO hrms.audit_log (tenant_id, actor_type, action, entity_type, correlation_id)
                    VALUES (?, 'SYSTEM_JOB', 'TEST_EVENT', 'SYSTEM', 'corr-test-1')
                    """,
                    tenantA
            );

            // REVOKE + trigger harus menolak DELETE/UPDATE pada audit_log
            assertThrows(DataAccessException.class,
                    () -> appJdbc.update("DELETE FROM hrms.audit_log WHERE tenant_id = ?", tenantA));
            return null;
        });
    }
}
