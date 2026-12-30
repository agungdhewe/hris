package hris.hrms.employee;

import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.PiiMaskingSerializer;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.SessionRegistryService;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.employee.dto.EmployeeDtos.*;
import hris.hrms.employee.port.DocumentStoragePort;
import hris.hrms.employee.port.MalwareScannerPort;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.employee.service.EmployeeDocumentService;
import hris.hrms.employee.service.EmployeeService;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateCompanyRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreatePayGroupRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateSiteRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UpsertModuleToggleRequest;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.masterpolicy.service.MasterOrgService;
import hris.hrms.masterpolicy.service.MasterPolicyService;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.security.crypto.FieldCryptoProperties;
import hris.hrms.security.crypto.FieldCryptoService;
import hris.hrms.tenancy.TenantRlsService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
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

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Integration test QA {@code employee} pada PostgreSQL 18 asli (Testcontainers)
 * dengan role non-superuser {@code hrms_app} ({@code NOBYPASSRLS}).
 */
@Testcontainers(disabledWithoutDocker = true)
class EmployeeIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    private static JdbcTemplate appJdbc;
    private static TenantRlsService rlsService;
    private static MasterOrgService orgService;
    private static MasterPolicyService policyService;
    private static EmployeeService employeeService;
    private static EmployeeDocumentService documentService;
    private static SessionRegistryService sessionRegistry;
    private static MalwareScannerPort.ScanStatus currentScanStatus = MalwareScannerPort.ScanStatus.CLEAN;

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
        Clock clock = Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC);
        ObjectMapper objectMapper = new ObjectMapper();
        PiiMaskingSerializer serializer = new PiiMaskingSerializer(objectMapper);
        PeriodLockChecker noLock = (t, c, d) -> false;

        String aesKey = Base64.getEncoder().encodeToString("12345678901234567890123456789012".getBytes());
        String biKey = Base64.getEncoder().encodeToString("blind-index-key-32-bytes-long-12".getBytes());
        FieldCryptoService crypto = new FieldCryptoService(new FieldCryptoProperties(
                true, "v1", Map.of("v1", aesKey), "v1", Map.of("v1", biKey),
                false, false, "http://localhost:9000", "ap-southeast-1", "hris-private-docs", "", ""
        ), appJdbc);

        IdempotencyService idempotency = new IdempotencyService(appJdbc, clock);
        AuditLogService audit = new AuditLogService(appJdbc, serializer);
        MasterPolicyRepository mpRepo = new MasterPolicyRepository(appJdbc);
        ModuleAccessService moduleAccess = new ModuleAccessService(mpRepo, rlsService);
        orgService = new MasterOrgService(mpRepo, rlsService, idempotency, audit, noLock, objectMapper, clock);
        policyService = new MasterPolicyService(mpRepo, moduleAccess, rlsService, idempotency, audit, noLock, objectMapper, clock);
        sessionRegistry = mock(SessionRegistryService.class);

        EmployeeRepository empRepo = new EmployeeRepository(appJdbc);
        employeeService = new EmployeeService(
                empRepo, rlsService, crypto, idempotency, audit, moduleAccess, noLock, sessionRegistry, objectMapper, clock
        );

        Map<String, byte[]> fakeBucket = new ConcurrentHashMap<>();
        DocumentStoragePort fakeStorage = new DocumentStoragePort() {
            @Override
            public void putObject(String key, byte[] content, String contentType) {
                fakeBucket.put(key, content);
            }

            @Override
            public InputStream getObjectStream(String key) {
                return new ByteArrayInputStream(fakeBucket.get(key));
            }

            @Override
            public void deleteObject(String key) {
                fakeBucket.remove(key);
            }
        };
        documentService = new EmployeeDocumentService(
                empRepo, rlsService, fakeStorage, (bytes, mime) -> currentScanStatus,
                idempotency, audit, objectMapper, clock
        );
    }

    @Test
    void shouldVerify3LayerEmployeeEncryptionScopingRehireBenchAndDocuments() throws Exception {
        HrisSessionPrincipal sysA = new HrisSessionPrincipal(1L, tenantAId, "TENANT_A", "sys_a", List.of("SYSTEM_ADMIN"), true, false);
        HrisSessionPrincipal hrA = new HrisSessionPrincipal(2L, tenantAId, "TENANT_A", "hr_a", List.of("HR_ADMIN"), true, false);
        HrisSessionPrincipal sysB = new HrisSessionPrincipal(3L, tenantBId, "TENANT_B", "sys_b", List.of("SYSTEM_ADMIN"), true, false);

        var compA = orgService.createCompany(sysA, new CreateCompanyRequest("PT_A", "PT Alpha", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit");
        var compClient = orgService.createCompany(sysA, new CreateCompanyRequest("CL_1", "PT Client", "CLIENT"), UUID.randomUUID(), "127.0.0.1", "JUnit");
        var siteA = orgService.createSite(sysA, new CreateSiteRequest(compA.id(), null, "HO", "Head Office", "Jakarta", null, "Asia/Jakarta", true), UUID.randomUUID(), "127.0.0.1", "JUnit");
        var pgA = policyService.createPayGroup(sysA, new CreatePayGroupRequest(compA.id(), "PG1", "Monthly", "MONTHLY", 20, 25, "PREVIOUS_WORKDAY"), UUID.randomUUID(), "127.0.0.1", "JUnit");

        // TC-EMP-P01: Create 3-layer employee dengan NIK terenkripsi
        EmployeeDetailResponse emp1 = employeeService.createEmployee(hrA, new CreateEmployeeRequest(
                "Budi Santoso", LocalDate.of(1990, 1, 1), "M", "budi@alpha.test", "081234567890", "Jakarta",
                "3171010101900001", "091234567890123", null, null, null,
                compA.id(), "EMP001", "PERMANENT", LocalDate.of(2025, 1, 1), null,
                pgA.id(), "TER_A", "GROSS", "TK/0", "BCA", "Budi Santoso", "1234567890",
                compClient.id(), siteA.id(), null, null, null, false
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertTrue(emp1.nikMasked().endsWith("0001"));
        assertFalse(emp1.nikMasked().contains("01010190"));

        // TC-EMP-N01: Duplikat NIK ternormalisasi dalam 1 tenant ditolak 409
        assertThrows(ConflictException.class, () -> employeeService.createEmployee(hrA, new CreateEmployeeRequest(
                "Budi Duplicate", null, null, null, null, null,
                "3171-0101-0190-0001", null, null, null, null,
                compA.id(), "EMP002", "PERMANENT", LocalDate.of(2025, 2, 1), null,
                pgA.id(), "TER_A", "GROSS", "TK/0", "BCA", "Budi", "111222333",
                compA.id(), siteA.id(), null, null, null, false
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // TC-EMP-E01: NIK sama di Tenant B diperbolehkan dengan blind_index berbeda
        var compB = orgService.createCompany(sysB, new CreateCompanyRequest("PT_B", "PT Beta", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit");
        var pgB = policyService.createPayGroup(sysB, new CreatePayGroupRequest(compB.id(), "PGB", "Monthly", "MONTHLY", 20, 25, "PREVIOUS_WORKDAY"), UUID.randomUUID(), "127.0.0.1", "JUnit");
        EmployeeDetailResponse empB = employeeService.createEmployee(sysB, new CreateEmployeeRequest(
                "Budi Tenant B", null, null, null, null, null,
                "3171010101900001", null, null, null, null,
                compB.id(), "EMP_B1", "PERMANENT", LocalDate.of(2025, 1, 1), null,
                pgB.id(), "TER_A", "GROSS", "TK/0", "BRI", "Budi B", "999888777",
                null, null, null, null, null, false
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertNotNull(empB);

        // TC-EMP-R01: Isolasi lintas tenant via RLS
        assertThrows(ResourceNotFoundException.class, () -> employeeService.getEmployeeDetail(sysB, emp1.employmentId()));

        // TC-EMP-P07: Unmask PII & Export CSV tercatat di audit_log
        UnmaskPiiResponse unmasked = employeeService.unmaskPii(hrA, emp1.employmentId(), "nik", "127.0.0.1", "JUnit");
        assertEquals("3171010101900001", unmasked.value());
        String csv = employeeService.exportEmployeesCsv(hrA, compA.id(), "127.0.0.1", "JUnit");
        assertTrue(csv.contains("EMP001"));

        Integer auditCount = rlsService.executeInTenantTransaction(tenantAId, () -> appJdbc.queryForObject(
                "SELECT count(*) FROM hrms.audit_log WHERE action IN ('UNMASK_PII', 'BULK_EXPORT')", Integer.class));
        assertEquals(2, auditCount);

        // TC-EMP-R02: CLIENT_SUPERVISOR hanya bisa akses supervisor-view untuk work_company_id miliknya
        long supUserId = rlsService.executeInTenantTransaction(tenantAId, () -> {
            long uid = appJdbc.queryForObject(
                    "INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status) VALUES (?, 'sup_cl1', 'sup@client.test', '$argon2id$x', 'ACTIVE') RETURNING id",
                    Long.class, tenantAId);
            appJdbc.update(
                    "INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type, scope_company_id, scope_site_id) VALUES (?, ?, 'CLIENT_SUPERVISOR', 'WORK_COMPANY', ?, ?)",
                    tenantAId, uid, compClient.id(), siteA.id());
            return uid;
        });
        HrisSessionPrincipal supPrincipal = new HrisSessionPrincipal(supUserId, tenantAId, "TENANT_A", "sup_cl1", List.of("CLIENT_SUPERVISOR"), true, false);
        assertEquals(1, employeeService.listForClientSupervisor(supPrincipal, 0, 10).size());
        assertThrows(AccessDeniedException.class, () -> employeeService.getEmployeeDetail(supPrincipal, emp1.employmentId()));
        assertThrows(AccessDeniedException.class, () -> employeeService.unmaskPii(supPrincipal, emp1.employmentId(), "nik", "127.0.0.1", "JUnit"));

        // TC-EMP-P06 & N03: Upload dokumen & blokir download bila PENDING_SCAN
        byte[] pdfBytes = "%PDF-1.7\nDummy KTP".getBytes();
        currentScanStatus = MalwareScannerPort.ScanStatus.PENDING_SCAN;
        DocumentUploadResponse pendingDoc = documentService.uploadDocument(
                hrA, emp1.personId(), emp1.employmentId(), "KTP", "ktp.pdf", pdfBytes, false, UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertThrows(AccessDeniedException.class, () -> documentService.downloadDocument(hrA, pendingDoc.id(), "127.0.0.1", "JUnit"));

        currentScanStatus = MalwareScannerPort.ScanStatus.CLEAN;
        DocumentUploadResponse cleanDoc = documentService.uploadDocument(
                hrA, emp1.personId(), emp1.employmentId(), "KTP", "ktp_clean.pdf", pdfBytes, false, UUID.randomUUID(), "127.0.0.1", "JUnit");
        try (var stream = documentService.downloadDocument(hrA, cleanDoc.id(), "127.0.0.1", "JUnit").stream()) {
            assertArrayEquals(pdfBytes, stream.readAllBytes());
        }

        // TC-EMP-P08: BENCH status
        employeeService.setBenchStatus(hrA, emp1.employmentId(), LocalDate.of(2026, 6, 1), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("BENCH", employeeService.getEmployeeDetail(hrA, emp1.employmentId()).employmentStatus());

        // TC-EMP-E03 & P05: Terminate & Rehire (reuse personId)
        long empUserId = rlsService.executeInTenantTransaction(tenantAId, () -> appJdbc.queryForObject(
                "INSERT INTO hrms.user_account (tenant_id, person_id, username, email, password_hash, status) VALUES (?, ?, 'budi', 'budi@alpha.test', '$argon2id$x', 'ACTIVE') RETURNING id",
                Long.class, tenantAId, emp1.personId()));
        employeeService.terminateEmployment(hrA, emp1.employmentId(),
                new TerminateEmploymentRequest("RESIGNED", LocalDate.of(2026, 7, 1), "Resign baik-baik"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        verify(sessionRegistry).revokeAllUserSessions(tenantAId, empUserId);

        EmployeeDetailResponse rehired = employeeService.createEmployee(hrA, new CreateEmployeeRequest(
                "Budi Santoso", null, null, null, null, null,
                "3171010101900001", null, null, null, null,
                compA.id(), "EMP001_R", "PERMANENT", LocalDate.of(2026, 9, 1), null,
                pgA.id(), "TER_A", "GROSS", "TK/0", "BCA", "Budi", "1234567890",
                compA.id(), siteA.id(), null, null, null, true
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals(emp1.personId(), rehired.personId());
        assertNotEquals(emp1.employmentId(), rehired.employmentId());

        // TC-EMP-P02: Mode Payroll Only (tanpa assignment)
        policyService.upsertModuleToggle(sysA, new UpsertModuleToggleRequest(compA.id(), "employee", false), UUID.randomUUID(), "127.0.0.1", "JUnit");
        EmployeeDetailResponse payrollOnlyEmp = employeeService.createEmployee(hrA, new CreateEmployeeRequest(
                "Siti Payroll", null, null, null, null, null,
                "3171010101900099", null, null, null, null,
                compA.id(), "EMP_PO1", "CONTRACT", LocalDate.of(2026, 10, 1), null,
                pgA.id(), "TER_A", "GROSS", "TK/0", "MANDIRI", "Siti", "555666777",
                null, null, null, null, null, false
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertNull(payrollOnlyEmp.siteId());
    }
}
