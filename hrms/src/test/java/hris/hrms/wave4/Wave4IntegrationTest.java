package hris.hrms.wave4;

import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.PiiMaskingSerializer;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.SessionRegistryService;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.compensation.domain.CompensationModels.PayrollComponentRow;
import hris.hrms.compensation.dto.CompensationDtos.*;
import hris.hrms.compensation.repository.CompensationRepository;
import hris.hrms.compensation.service.CompensationService;
import hris.hrms.disciplinary.repository.DisciplinaryRepository;
import hris.hrms.disciplinary.service.DisciplinaryService;
import hris.hrms.employee.dto.EmployeeDtos.CreateEmployeeRequest;
import hris.hrms.employee.port.DocumentStoragePort;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.employee.service.EmployeeService;
import hris.hrms.exitclearance.dto.ExitClearanceDtos.CreateExitCaseRequest;
import hris.hrms.exitclearance.repository.ExitClearanceRepository;
import hris.hrms.exitclearance.service.ExitClearanceService;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateCompanyRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreatePayGroupRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateSiteRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateTaxOfficeRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UpsertModuleToggleRequest;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.masterpolicy.service.MasterOrgService;
import hris.hrms.masterpolicy.service.MasterPolicyService;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.mutation.repository.MutationRepository;
import hris.hrms.mutation.service.MutationService;
import hris.hrms.notification.NotificationOutboxService;
import hris.hrms.payroll.domain.PayrollModels.PayrollPeriodRow;
import hris.hrms.payroll.domain.PayrollModels.PayrollRunRow;
import hris.hrms.payroll.domain.PayrollModels.TaxOfficeRecapRow;
import hris.hrms.payroll.dto.PayrollDtos.*;
import hris.hrms.payroll.repository.PayrollRepository;
import hris.hrms.payroll.service.PayrollService;
import hris.hrms.payroll.service.ProrataCalculator;
import hris.hrms.payroll.service.Wave4ScheduledJobs;
import hris.hrms.payroll.tax.*;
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

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Integration test QA Gelombang 4 (compensation-benefit, PPh 21 DB-driven, payroll, & ShedLock publish)
 * pada PostgreSQL 18 asli (Testcontainers) dengan role non-superuser {@code hrms_app}.
 */
@Testcontainers(disabledWithoutDocker = true)
class Wave4IntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    static JdbcTemplate adminJdbc;
    static TenantRlsService rlsService;
    static MasterOrgService masterOrgService;
    static MasterPolicyService masterPolicyService;
    static EmployeeService employeeService;
    static CompensationService compensationService;
    static PayrollService payrollService;
    static ExitClearanceService exitClearanceService;
    static Wave4ScheduledJobs scheduledJobs;
    static DocumentStoragePort storageMock;
    static AtomicReference<Instant> mutableNow;

    static long tenantId;
    static long companyId;
    static long headOfficeTaxOfficeId;
    static long headOfficeSiteId;
    static long payGroupId;
    static HrisSessionPrincipal sysAdminActor;
    static HrisSessionPrincipal payrollActor;
    static HrisSessionPrincipal hrActor;
    static HrisSessionPrincipal clientSupActor;

    @BeforeAll
    static void setup() throws Exception {
        DriverManagerDataSource adminDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        adminJdbc = new JdbcTemplate(adminDs);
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
                .replace(":'hrms_migrator_password'", "'hrms_migrator_pw'")
                .replace(":'ess_migrator_password'", "'ess_migrator_pw'")
                .replace(":'hrms_app_password'", "'hrms_app_pw'")
                .replace(":'ess_app_password'", "'ess_app_pw'");
        adminJdbc.execute(bootstrapSql);

        DriverManagerDataSource appDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl() + "?currentSchema=hrms", "hrms_app", "hrms_app_pw");
        JdbcTemplate appJdbc = new JdbcTemplate(appDs);
        rlsService = new TenantRlsService(appJdbc, new TransactionTemplate(new JdbcTransactionManager(appDs)));

        mutableNow = new AtomicReference<>(Instant.parse("2026-07-01T02:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return mutableNow.get(); }
        };

        ObjectMapper mapper = new ObjectMapper();
        AuditLogService audit = new AuditLogService(appJdbc, new PiiMaskingSerializer(mapper));
        IdempotencyService idempotency = new IdempotencyService(appJdbc, mutableClock);
        MasterPolicyRepository mpRepo = new MasterPolicyRepository(appJdbc);
        ModuleAccessService moduleAccess = new ModuleAccessService(mpRepo, rlsService);
        PeriodLockChecker noLock = (t, c, d) -> false;

        String keyB64 = Base64.getEncoder().encodeToString("0123456789ABCDEF0123456789ABCDEF".getBytes());
        FieldCryptoService crypto = new FieldCryptoService(new FieldCryptoProperties(
                true, "v1", Map.of("v1", keyB64), "v1", Map.of("v1", keyB64),
                false, false, "http://localhost:9000", "ap-southeast-1", "hris-private-docs", "", ""
        ), appJdbc);

        masterOrgService = new MasterOrgService(mpRepo, rlsService, idempotency, audit, noLock, mapper, mutableClock);
        masterPolicyService = new MasterPolicyService(mpRepo, moduleAccess, rlsService, idempotency, audit, noLock, mapper, mutableClock);

        EmployeeRepository empRepo = new EmployeeRepository(appJdbc);
        SessionRegistryService sessionMock = mock(SessionRegistryService.class);
        employeeService = new EmployeeService(empRepo, rlsService, crypto, idempotency, audit, moduleAccess, noLock, sessionMock, mapper, mutableClock);

        DisciplinaryService discService = new DisciplinaryService(
                new DisciplinaryRepository(appJdbc), empRepo, rlsService, moduleAccess, idempotency, audit, mapper, mutableClock);
        MutationService mutService = new MutationService(
                new MutationRepository(appJdbc), empRepo, discService, rlsService, moduleAccess, idempotency, audit, mapper, mutableClock);
        exitClearanceService = new ExitClearanceService(
                new ExitClearanceRepository(appJdbc), empRepo, mutService, sessionMock, rlsService, moduleAccess, idempotency, audit, mapper, mutableClock);

        CompensationRepository compRepo = new CompensationRepository(appJdbc);
        compensationService = new CompensationService(compRepo, empRepo, discService, rlsService, moduleAccess, idempotency, audit, mapper, mutableClock);

        Pph21TaxCalculator taxCalc = new Pph21TaxCalculator(
                new TaxReferenceRepository(appJdbc),
                List.of(new PermanentEmployeeTaxStrategy(), new DailyNonPermanentTaxStrategy(), new NonEmployeeTaxStrategy())
        );
        storageMock = mock(DocumentStoragePort.class);
        NotificationOutboxService outboxMock = mock(NotificationOutboxService.class);

        payrollService = new PayrollService(
                new PayrollRepository(appJdbc), compRepo, taxCalc, new ProrataCalculator(),
                exitClearanceService, storageMock, outboxMock, rlsService, moduleAccess,
                idempotency, audit, mapper, mutableClock
        );
        scheduledJobs = new Wave4ScheduledJobs(adminJdbc, rlsService, payrollService, mutableClock);

        tenantId = adminJdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TEN-W4', 'Tenant Wave 4') RETURNING id", Long.class);
        long userId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status)
                VALUES (?, 'payroll_w4', 'payroll_w4@test.local', 'hash', 'ACTIVE') RETURNING id
                """, Long.class, tenantId);

        sysAdminActor = new HrisSessionPrincipal(userId, tenantId, "TEN-W4", "sys", List.of("SYSTEM_ADMIN"), true, false);
        payrollActor = new HrisSessionPrincipal(userId, tenantId, "TEN-W4", "payroll_w4", List.of("PAYROLL_OFFICER"), true, false);
        hrActor = new HrisSessionPrincipal(userId, tenantId, "TEN-W4", "hr_w4", List.of("HR_ADMIN"), true, false);
        clientSupActor = new HrisSessionPrincipal(userId, tenantId, "TEN-W4", "cs_w4", List.of("CLIENT_SUPERVISOR"), true, false);

        companyId = masterOrgService.createCompany(sysAdminActor, new CreateCompanyRequest("CMP-W4", "PT Payroll W4", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        headOfficeTaxOfficeId = masterOrgService.createTaxOffice(sysAdminActor, new CreateTaxOfficeRequest(companyId, "KPP-HO", "011", "KPP Pratama Jakarta", "01.000.000.0-011.000", "011000"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        headOfficeSiteId = masterOrgService.createSite(sysAdminActor, new CreateSiteRequest(companyId, headOfficeTaxOfficeId, "HO-JKT", "Kantor Pusat", "Jakarta", null, "Asia/Jakarta", true), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        payGroupId = masterPolicyService.createPayGroup(sysAdminActor, new CreatePayGroupRequest(companyId, "PG-W4", "Monthly W4", "MONTHLY", 20, 25, "PREVIOUS_WORKDAY"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();

        for (String mod : List.of("compensation-benefit", "payroll", "exit-clearance")) {
            masterPolicyService.upsertModuleToggle(sysAdminActor, new UpsertModuleToggleRequest(null, mod, true), UUID.randomUUID(), "127.0.0.1", "JUnit");
        }
    }

    @Test
    void compensationAndPayroll_fullCycle_payrollOnlyFallback_reopen_hardBlock_andExports() {
        // RBAC check
        assertThrows(AccessDeniedException.class, () -> compensationService.listComponents(clientSupActor, companyId, true));
        assertThrows(AccessDeniedException.class, () -> payrollService.listRuns(clientSupActor, companyId, null, 0, 10));

        // Create components
        PayrollComponentRow basic = compensationService.createComponent(
                payrollActor,
                new CreatePayrollComponentRequest(companyId, "BASIC", "Gaji Pokok", "FIXED_EARNING",
                        true, true, null, "NONE", true, "FULL", 10, "FIXED"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        PayrollComponentRow meal = compensationService.createComponent(
                payrollActor,
                new CreatePayrollComponentRequest(companyId, "MEAL", "Tunjangan Makan", "VARIABLE_EARNING",
                        false, true, null, "NONE", false, "FULL", 20, "IMPORT"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        PayrollComponentRow loan = compensationService.createComponent(
                payrollActor,
                new CreatePayrollComponentRequest(companyId, "LOAN", "Potongan Pinjaman", "OTHER_DEDUCTION",
                        false, false, null, "NONE", false, "NONE", 50, "MANUAL"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );

        // Payroll Only employee (site_id = NULL) -> tax_office_id must fallback to Head Office!
        long empId = employeeService.createEmployee(
                hrActor,
                new CreateEmployeeRequest(
                        "Budi Payroll Only", null, null, null, null, null,
                        "3174010101900099", null, null, "budi.po@test.local", null,
                        companyId, "PO-01", "PERMANENT", LocalDate.of(2026, 1, 1), null, payGroupId,
                        "PERMANENT", "GROSS", "TK/0", "BCA", "Budi", "1234567890",
                        companyId, null, null, null, null, false
                ),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ).employmentId();

        // Assign salary 10,000,000
        compensationService.assignCompensation(
                payrollActor,
                new CreateCompensationAssignmentRequest(empId, basic.id(), new BigDecimal("10000000"),
                        LocalDate.of(2026, 7, 1), null, "MANUAL", "Gaji awal", null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );

        // Hard delete used component -> 409 Conflict
        assertThrows(ConflictException.class, () ->
                compensationService.deactivateComponent(payrollActor, basic.id(), true, UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Atomic variable import rollback on invalid row
        assertThrows(ConflictException.class, () ->
                compensationService.commitVariableImport(
                        payrollActor,
                        new VariableImportBatchRequest(List.of(
                                new VariableImportRow(empId, "MEAL", new BigDecimal("500000"), LocalDate.of(2026, 7, 15), "Bonus"),
                                new VariableImportRow(999999L, "MEAL", new BigDecimal("100000"), LocalDate.of(2026, 7, 15), "Invalid")
                        )),
                        UUID.randomUUID(), "127.0.0.1", "JUnit"
                ));

        // Create period with payDate on Saturday 2026-07-25 -> adjusted to Friday 2026-07-24
        PayrollPeriodRow period = payrollService.createPeriod(
                payrollActor,
                new CreatePayrollPeriodRequest(
                        companyId, payGroupId, 2026, 7, 1,
                        LocalDate.of(2026, 6, 21), LocalDate.of(2026, 7, 20),
                        LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31),
                        LocalDate.of(2026, 7, 25)
                ),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertEquals(LocalDate.of(2026, 7, 24), period.payDate());

        // Create REGULAR run
        PayrollRunRow run = payrollService.createRun(
                payrollActor,
                new CreatePayrollRunRequest(period.id(), "REGULAR", "RUN-2026-07", "MANUAL", null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );

        // Duplicate active REGULAR run -> 409 Conflict
        assertThrows(ConflictException.class, () ->
                payrollService.createRun(payrollActor,
                        new CreatePayrollRunRequest(period.id(), "REGULAR", "RUN-DUP", "MANUAL", null),
                        UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Calculate run
        PayrollRunDetailResponse calc = payrollService.calculateRun(
                payrollActor, run.id(), new CalculatePayrollRequest("CALENDAR_DAYS", null, 1, List.of(empId), false),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertEquals("CALCULATED", calc.run().status());
        assertEquals(1, calc.employees().size());
        assertNull(calc.snapshots().getFirst().siteId());
        assertEquals(headOfficeTaxOfficeId, calc.snapshots().getFirst().taxOfficeId());
        assertTrue(calc.employees().getFirst().pph21Amount().compareTo(BigDecimal.ZERO) > 0);
        assertTrue(calc.employees().getFirst().bpjsEmployeeTotal().compareTo(BigDecimal.ZERO) > 0);

        // Payslip NOT accessible before PUBLISH
        assertThrows(ResourceNotFoundException.class, () ->
                payrollService.getPublishedPayslipForEmployee(tenantId, run.id(), empId));

        // Lock -> Reopen (with reason) -> Re-lock -> Mark Paid -> Publish
        PayrollRunRow locked = payrollService.lockRun(payrollActor, run.id(), new LockPayrollRequest(false, null), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("LOCKED", locked.status());

        PayrollRunRow reopened = payrollService.reopenRun(payrollActor, run.id(), new ReopenPayrollRequest("Koreksi tunjangan"), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("CALCULATED", reopened.status());

        payrollService.lockRun(payrollActor, run.id(), new LockPayrollRequest(false, null), UUID.randomUUID(), "127.0.0.1", "JUnit");
        PayrollRunRow paid = payrollService.markPaid(payrollActor, run.id(), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("PAID", paid.status());

        // Cannot REOPEN after PAID
        assertThrows(ConflictException.class, () ->
                payrollService.reopenRun(payrollActor, run.id(), new ReopenPayrollRequest("Terlambat"), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Publish payslips & verify RustFS + tax recap + bank CSV
        PayrollRunRow published = payrollService.publishPayslips(payrollActor, run.id(), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertNotNull(published.publishedAt());
        assertNotNull(payrollService.getPublishedPayslipForEmployee(tenantId, run.id(), empId));
        verify(storageMock, atLeastOnce()).putObject(anyString(), any(byte[].class), eq("application/pdf"));

        List<TaxOfficeRecapRow> recap = payrollService.exportTaxOfficeRecap(payrollActor, run.id(), "127.0.0.1", "JUnit");
        assertEquals(1, recap.size());
        assertEquals(headOfficeTaxOfficeId, recap.getFirst().taxOfficeId());

        String csv = payrollService.exportBankCsv(payrollActor, run.id(), "127.0.0.1", "JUnit");
        assertTrue(csv.contains("PO-01"));

        // Exit clearance HARD_BLOCK on final payroll
        adminJdbc.update("""
                INSERT INTO hrms.exit_clearance_template (tenant_id, company_id, unit_code, item_name, owner_role, is_mandatory)
                VALUES (?, ?, 'IT', 'Kembalikan Laptop', 'HR_ADMIN', true)
                """, tenantId, companyId);
        exitClearanceService.createExitCase(
                hrActor,
                new CreateExitCaseRequest(empId, "RESIGNATION", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 15), "Resign", "b@test.local", true, null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        PayrollPeriodRow augPeriod = payrollService.createPeriod(
                payrollActor,
                new CreatePayrollPeriodRequest(companyId, payGroupId, 2026, 8, 1,
                        LocalDate.of(2026, 7, 21), LocalDate.of(2026, 8, 20),
                        LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), LocalDate.of(2026, 8, 25)),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        PayrollRunRow augRun = payrollService.createRun(
                payrollActor,
                new CreatePayrollRunRequest(augPeriod.id(), "REGULAR", "RUN-2026-08", "SCHEDULED", Instant.parse("2026-08-25T01:00:00Z")),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        payrollService.calculateRun(
                payrollActor, augRun.id(),
                new CalculatePayrollRequest("CALENDAR_DAYS", null, 1, List.of(empId), true),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        // Lock without override -> HARD_BLOCK (409)
        assertThrows(ConflictException.class, () ->
                payrollService.lockRun(payrollActor, augRun.id(), new LockPayrollRequest(false, null), UUID.randomUUID(), "127.0.0.1", "JUnit"));
        // Lock with SYSTEM_ADMIN emergency override -> succeeds
        PayrollRunRow augLocked = payrollService.lockRun(
                sysAdminActor, augRun.id(), new LockPayrollRequest(true, "Override direksi"), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("LOCKED", augLocked.status());

        // Mark paid & test ShedLock scheduled publish
        payrollService.markPaid(payrollActor, augRun.id(), UUID.randomUUID(), "127.0.0.1", "JUnit");
        mutableNow.set(Instant.parse("2026-08-25T02:00:00Z"));
        scheduledJobs.runPayslipPublishSweep();
        assertNotNull(payrollService.getPublishedPayslipForEmployee(tenantId, augRun.id(), empId));
    }
}
