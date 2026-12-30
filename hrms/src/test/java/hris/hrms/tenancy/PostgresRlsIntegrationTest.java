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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration test skema Flyway, PostgreSQL 18 RLS, dan trigger append-only {@code audit_log}
 * menggunakan Testcontainers PostgreSQL 18 (dilarang mengganti dengan H2).
 */
@Testcontainers(disabledWithoutDocker = true)
class PostgresRlsIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"));

    @Test
    void shouldMigrateFlywayEnforceRlsAndProtectAuditLog() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(),
                POSTGRES.getPassword()
        );

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE EXTENSION IF NOT EXISTS btree_gist");

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .schemas("hrms", "public")
                .defaultSchema("hrms")
                .locations("filesystem:../shared-db/hrms/migrations")
                .load();
        var result = flyway.migrate();
        assertTrue(result.migrationsExecuted >= 2);

        TransactionTemplate txTemplate = new TransactionTemplate(new JdbcTransactionManager(dataSource));
        TenantRlsService rlsService = new TenantRlsService(jdbc, txTemplate);

        Long tenantId = jdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TENANT_A', 'Tenant A') RETURNING id",
                Long.class
        );

        rlsService.executeInTenantTransaction(tenantId, () -> {
            String currentSetting = jdbc.queryForObject(
                    "SELECT current_setting('app.tenant_id', true)",
                    String.class
            );
            assertEquals(String.valueOf(tenantId), currentSetting);

            jdbc.update(
                    """
                    INSERT INTO hrms.audit_log (tenant_id, actor_type, action, entity_type, correlation_id)
                    VALUES (?, 'SYSTEM_JOB', 'TEST_EVENT', 'SYSTEM', 'corr-test-1')
                    """,
                    tenantId
            );

            assertThrows(DataAccessException.class,
                    () -> jdbc.update("DELETE FROM hrms.audit_log WHERE tenant_id = ?", tenantId));
            return null;
        });
    }
}
