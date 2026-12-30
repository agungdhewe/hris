package hris.hrms.audit;

import hris.hrms.audit.dto.AuditLogDtos.AuditLogFilter;
import hris.hrms.audit.dto.AuditLogDtos.AuditLogSummaryItem;
import hris.hrms.audit.repository.AuditLogRepository;
import hris.hrms.audit.service.AuditQueryService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.tenancy.TenantRlsService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration test QA {@code audit-versioning} & {@code security-crosscutting}
 * pada PostgreSQL 18 asli (Testcontainers) dengan user non-superuser {@code hrms_app}.
 */
@Testcontainers(disabledWithoutDocker = true)
class AuditVersioningAndSecurityTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    private static JdbcTemplate appJdbc;
    private static TenantRlsService rlsService;
    private static AuditLogService auditLogService;
    private static AuditQueryService auditQueryService;
    private static long tenantAId;
    private static long tenantBId;

    @BeforeAll
    static void setup() throws Exception {
        DriverManagerDataSource adminDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()
        );
        JdbcTemplate adminJdbc = new JdbcTemplate(adminDs);
        adminJdbc.execute("CREATE EXTENSION IF NOT EXISTS btree_gist");

        Flyway.configure()
                .dataSource(adminDs)
                .schemas("hrms", "public")
                .defaultSchema("hrms")
                .locations("filesystem:../shared-db/hrms/migrations")
                .load()
                .migrate();

        adminJdbc.execute("CREATE SCHEMA IF NOT EXISTS ess");
        String bootstrapSql = Files.readString(Path.of("..", "shared-db", "bootstrap-roles.sql"))
                .replace(":\"db_name\"", "\"" + POSTGRES.getDatabaseName() + "\"")
                .replace(":'hrms_migrator_password'", "'test_hrms_mig'")
                .replace(":'ess_migrator_password'", "'test_ess_mig'")
                .replace(":'hrms_app_password'", "'test_hrms_pw'")
                .replace(":'ess_app_password'", "'test_ess_pw'");
        adminJdbc.execute(bootstrapSql);

        tenantAId = adminJdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TENANT_A', 'PT Alpha') RETURNING id", Long.class);
        tenantBId = adminJdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TENANT_B', 'PT Beta') RETURNING id", Long.class);

        DriverManagerDataSource appDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), "hrms_app", "test_hrms_pw"
        );
        appJdbc = new JdbcTemplate(appDs);
        rlsService = new TenantRlsService(appJdbc, new TransactionTemplate(new JdbcTransactionManager(appDs)));
        PiiMaskingSerializer serializer = new PiiMaskingSerializer(new ObjectMapper());
        auditLogService = new AuditLogService(appJdbc, serializer);
        auditQueryService = new AuditQueryService(new AuditLogRepository(appJdbc), auditLogService, rlsService);
    }

    @Test
    void shouldEnforceAppendOnlySelfAuditRbacSqliWhitelistAndEmptyRls() {
        long comp1 = rlsService.executeInTenantTransaction(tenantAId, () -> appJdbc.queryForObject(
                "INSERT INTO hrms.company (tenant_id, company_code, name, company_type) VALUES (?, 'C1', 'PT C1', 'INTERNAL') RETURNING id",
                Long.class, tenantAId));
        long comp2 = rlsService.executeInTenantTransaction(tenantAId, () -> appJdbc.queryForObject(
                "INSERT INTO hrms.company (tenant_id, company_code, name, company_type) VALUES (?, 'C2', 'PT C2', 'INTERNAL') RETURNING id",
                Long.class, tenantAId));

        long scopedAuditorUid = rlsService.executeInTenantTransaction(tenantAId, () -> {
            long uid = appJdbc.queryForObject(
                    "INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status) VALUES (?, 'aud_c1', 'aud@c1.test', '$argon2id$x', 'ACTIVE') RETURNING id",
                    Long.class, tenantAId);
            appJdbc.update(
                    "INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type, scope_company_id) VALUES (?, ?, 'AUDITOR', 'EMPLOYER_COMPANY', ?)",
                    tenantAId, uid, comp1);
            return uid;
        });

        // Tulis event audit dengan payload XSS + secret + PII
        rlsService.executeInTenantTransaction(tenantAId, () -> {
            auditLogService.record(new AuditEventRequest(
                    tenantAId, comp1, AuditEventRequest.ActorType.USER, 10L, "HR_ADMIN", null,
                    "UPDATE", "employment", "1", null,
                    Map.of("password", "secret123", "nik", "3171010101900001", "xss", "<script>alert(1)</script>"),
                    "Update lokasi", "127.0.0.1", "JUnit", "corr-aud-1"
            ));
            auditLogService.record(new AuditEventRequest(
                    tenantAId, comp2, AuditEventRequest.ActorType.USER, 11L, "HR_ADMIN", null,
                    "CREATE", "employment", "2", null, Map.of("ok", true), null, "127.0.0.1", "JUnit", "corr-aud-2"
            ));
            return null;
        });

        // TC-AUD-N01: UPDATE & DELETE pada audit_log ditolak oleh PostgreSQL
        rlsService.executeInTenantTransaction(tenantAId, () -> {
            assertThrows(DataAccessException.class, () -> appJdbc.update("UPDATE hrms.audit_log SET reason = 'hacked'"));
            assertThrows(DataAccessException.class, () -> appJdbc.update("DELETE FROM hrms.audit_log"));
            return null;
        });

        // TC-SEC-09: RLS dengan app.tenant_id kosong ('') mengembalikan 0 baris tanpa error cast bigint
        Integer emptyRlsCount = appJdbc.queryForObject(
                "SELECT count(*) FROM hrms.audit_log",
                Integer.class
        );
        assertEquals(0, emptyRlsCount);

        HrisSessionPrincipal auditorC1 = new HrisSessionPrincipal(scopedAuditorUid, tenantAId, "TENANT_A", "aud_c1", List.of("AUDITOR"), true, false);
        HrisSessionPrincipal auditorB = new HrisSessionPrincipal(99L, tenantBId, "TENANT_B", "aud_b", List.of("AUDITOR"), true, false);
        HrisSessionPrincipal payrollA = new HrisSessionPrincipal(12L, tenantAId, "TENANT_A", "pay_a", List.of("PAYROLL_OFFICER"), true, false);
        HrisSessionPrincipal empA = new HrisSessionPrincipal(13L, tenantAId, "TENANT_A", "emp_a", List.of("EMPLOYEE"), true, false);

        // TC-AUD-R02: Scoped AUDITOR hanya melihat company C1 dan ditolak mengakses C2
        List<AuditLogSummaryItem> c1Logs = auditQueryService.search(auditorC1,
                new AuditLogFilter(null, null, null, null, null, null, null, null, null, null, null, 0, 20));
        assertEquals(1, c1Logs.size());
        assertThrows(AccessDeniedException.class, () -> auditQueryService.search(auditorC1,
                new AuditLogFilter(null, null, null, null, null, null, null, comp2, null, null, null, 0, 20)));

        // TC-AUD-R01: Isolasi lintas tenant
        assertTrue(auditQueryService.search(auditorB,
                new AuditLogFilter(null, null, null, null, null, null, null, null, null, null, null, 0, 20)).isEmpty());

        // TC-AUD-P05: Export CSV menulis self-audit AUDIT_EXPORT
        String csv = auditQueryService.exportCsv(auditorC1,
                new AuditLogFilter(null, null, null, null, null, null, null, null, null, null, null, 0, 20),
                "127.0.0.1", "JUnit");
        assertTrue(csv.contains("corr-aud-1"));
        List<AuditLogSummaryItem> exportLogs = auditQueryService.search(auditorC1,
                new AuditLogFilter(null, null, null, null, "AUDIT_EXPORT", null, null, null, null, null, null, 0, 20));
        assertEquals(1, exportLogs.size());

        // TC-AUD-N04 / TC-SEC-07: Dynamic ORDER BY SQLi ditolak
        assertThrows(IllegalArgumentException.class, () -> auditQueryService.search(auditorC1,
                new AuditLogFilter(null, null, null, null, null, null, null, null, null, "occurred_at;DELETE FROM audit_log--", "DESC", 0, 20)));

        // TC-AUD-R03 & R04: PAYROLL_OFFICER ditolak baca LOGIN_FAILED/disciplinary; EMPLOYEE ditolak total
        assertThrows(AccessDeniedException.class, () -> auditQueryService.search(payrollA,
                new AuditLogFilter(null, null, null, null, "LOGIN_FAILED", null, null, null, null, null, null, 0, 20)));
        assertThrows(AccessDeniedException.class, () -> auditQueryService.search(empA,
                new AuditLogFilter(null, null, null, null, null, null, null, null, null, null, null, 0, 20)));
    }
}
