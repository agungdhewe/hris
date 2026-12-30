package hris.hrms.wave3;

import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.PiiMaskingSerializer;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.SessionRegistryService;
import hris.hrms.career.domain.CareerModels.CareerHistoryRow;
import hris.hrms.career.dto.CareerDtos.CreateCareerChangeRequest;
import hris.hrms.career.repository.CareerRepository;
import hris.hrms.career.service.CareerService;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.disciplinary.domain.DisciplinaryModels.DisciplinaryRecordRow;
import hris.hrms.disciplinary.dto.DisciplinaryDtos.IssueDisciplinaryRequest;
import hris.hrms.disciplinary.dto.DisciplinaryDtos.RevokeDisciplinaryRequest;
import hris.hrms.disciplinary.repository.DisciplinaryRepository;
import hris.hrms.disciplinary.service.DisciplinaryService;
import hris.hrms.employee.domain.EmployeeModels.AssignmentRow;
import hris.hrms.employee.dto.EmployeeDtos.CreateEmployeeRequest;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.employee.service.EmployeeService;
import hris.hrms.exitclearance.domain.ExitClearanceModels.ExitCaseRow;
import hris.hrms.exitclearance.dto.ExitClearanceDtos.*;
import hris.hrms.exitclearance.repository.ExitClearanceRepository;
import hris.hrms.exitclearance.service.ExitClearanceService;
import hris.hrms.exitclearance.service.Wave3ScheduledJobs;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateCompanyRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreatePayGroupRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateSiteRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UpsertModuleToggleRequest;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.masterpolicy.service.MasterOrgService;
import hris.hrms.masterpolicy.service.MasterPolicyService;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.mutation.domain.MutationModels.MutationRequestRow;
import hris.hrms.mutation.dto.MutationDtos.CreateMutationRequest;
import hris.hrms.mutation.repository.MutationRepository;
import hris.hrms.mutation.service.MutationService;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingCaseRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTemplateRow;
import hris.hrms.onboarding.dto.OnboardingDtos.*;
import hris.hrms.onboarding.repository.OnboardingRepository;
import hris.hrms.onboarding.service.OnboardingService;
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
import static org.mockito.Mockito.*;

/**
 * Integration test QA Gelombang 3 (onboarding, career, mutation, disciplinary, exit-clearance, & ShedLock jobs)
 * pada PostgreSQL 18 asli (Testcontainers) dengan role non-superuser {@code hrms_app}.
 */
@Testcontainers(disabledWithoutDocker = true)
class Wave3IntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    static JdbcTemplate adminJdbc;
    static JdbcTemplate appJdbc;
    static TenantRlsService rlsService;
    static MasterOrgService masterOrgService;
    static MasterPolicyService masterPolicyService;
    static EmployeeService employeeService;
    static EmployeeRepository employeeRepository;
    static OnboardingService onboardingService;
    static DisciplinaryService disciplinaryService;
    static CareerService careerService;
    static MutationService mutationService;
    static ExitClearanceService exitClearanceService;
    static Wave3ScheduledJobs scheduledJobs;
    static SessionRegistryService sessionRegistryMock;
    static AtomicReference<Instant> mutableNow;

    static long tenantId;
    static long companyAId;
    static long companyBId;
    static long siteAId;
    static long payGroupAId;
    static long hrUserId;
    static long oldManagerUserId;
    static long newManagerUserId;
    static HrisSessionPrincipal hrActor;
    static HrisSessionPrincipal sysAdminActor;
    static HrisSessionPrincipal clientSupActor;

    @BeforeAll
    static void setupSchemaAndServices() throws Exception {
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
        appJdbc = new JdbcTemplate(appDs);
        TransactionTemplate txTemplate = new TransactionTemplate(new JdbcTransactionManager(appDs));
        rlsService = new TenantRlsService(appJdbc, txTemplate);

        mutableNow = new AtomicReference<>(Instant.parse("2026-06-10T02:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return mutableNow.get();
            }
        };

        ObjectMapper mapper = new ObjectMapper();
        String keyB64 = Base64.getEncoder().encodeToString("0123456789ABCDEF0123456789ABCDEF".getBytes());
        FieldCryptoService crypto = new FieldCryptoService(new FieldCryptoProperties(
                true, "v1", Map.of("v1", keyB64), "v1", Map.of("v1", keyB64),
                false, false, "http://localhost:9000", "ap-southeast-1", "hris-private-docs", "", ""
        ), appJdbc);
        AuditLogService auditLogService = new AuditLogService(appJdbc, new PiiMaskingSerializer(mapper));
        IdempotencyService idempotencyService = new IdempotencyService(appJdbc, mutableClock);
        MasterPolicyRepository masterPolicyRepo = new MasterPolicyRepository(appJdbc);
        ModuleAccessService moduleAccessService = new ModuleAccessService(masterPolicyRepo, rlsService);
        PeriodLockChecker noLock = (t, c, d) -> false;
        sessionRegistryMock = mock(SessionRegistryService.class);

        masterOrgService = new MasterOrgService(masterPolicyRepo, rlsService, idempotencyService, auditLogService, noLock, mapper, mutableClock);
        masterPolicyService = new MasterPolicyService(masterPolicyRepo, moduleAccessService, rlsService, idempotencyService, auditLogService, noLock, mapper, mutableClock);
        employeeRepository = new EmployeeRepository(appJdbc);
        employeeService = new EmployeeService(
                employeeRepository, rlsService, crypto, idempotencyService, auditLogService,
                moduleAccessService, noLock, sessionRegistryMock, mapper, mutableClock);

        onboardingService = new OnboardingService(
                new OnboardingRepository(appJdbc), employeeRepository, rlsService, moduleAccessService,
                idempotencyService, auditLogService, sessionRegistryMock, mapper, mutableClock);
        disciplinaryService = new DisciplinaryService(
                new DisciplinaryRepository(appJdbc), employeeRepository, rlsService, moduleAccessService,
                idempotencyService, auditLogService, mapper, mutableClock);
        careerService = new CareerService(
                new CareerRepository(appJdbc), employeeRepository, disciplinaryService, rlsService, moduleAccessService,
                idempotencyService, auditLogService, mapper, mutableClock);
        mutationService = new MutationService(
                new MutationRepository(appJdbc), employeeRepository, disciplinaryService, rlsService, moduleAccessService,
                idempotencyService, auditLogService, mapper, mutableClock);
        exitClearanceService = new ExitClearanceService(
                new ExitClearanceRepository(appJdbc), employeeRepository, mutationService, sessionRegistryMock, rlsService,
                moduleAccessService, idempotencyService, auditLogService, mapper, mutableClock);
        scheduledJobs = new Wave3ScheduledJobs(
                adminJdbc, rlsService, careerService, mutationService, disciplinaryService, exitClearanceService, mutableClock);

        tenantId = adminJdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TEN-W3', 'Tenant Wave 3') RETURNING id", Long.class);
        hrUserId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status)
                VALUES (?, 'hr_w3', 'hr_w3@test.local', 'hash', 'ACTIVE') RETURNING id
                """, Long.class, tenantId);
        oldManagerUserId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status)
                VALUES (?, 'mgr_old', 'mgr_old@test.local', 'hash', 'ACTIVE') RETURNING id
                """, Long.class, tenantId);
        newManagerUserId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status)
                VALUES (?, 'mgr_new', 'mgr_new@test.local', 'hash', 'ACTIVE') RETURNING id
                """, Long.class, tenantId);

        hrActor = new HrisSessionPrincipal(hrUserId, tenantId, "TEN-W3", "hr_w3", List.of("HR_ADMIN"), true, false);
        sysAdminActor = new HrisSessionPrincipal(hrUserId, tenantId, "TEN-W3", "hr_w3", List.of("SYSTEM_ADMIN"), true, false);
        clientSupActor = new HrisSessionPrincipal(hrUserId, tenantId, "TEN-W3", "client_sup", List.of("CLIENT_SUPERVISOR"), true, false);

        companyAId = masterOrgService.createCompany(sysAdminActor, new CreateCompanyRequest("CMP-A", "PT Sumber A", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        companyBId = masterOrgService.createCompany(sysAdminActor, new CreateCompanyRequest("CMP-B", "PT Klien B", "CLIENT"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        siteAId = masterOrgService.createSite(sysAdminActor, new CreateSiteRequest(companyAId, null, "SITE-A", "Kantor A", "Jakarta", null, "Asia/Jakarta", true), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        payGroupAId = masterPolicyService.createPayGroup(sysAdminActor, new CreatePayGroupRequest(companyAId, "PG-A", "Monthly A", "MONTHLY", 20, 25, "PREVIOUS_WORKDAY"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();

        for (String mod : List.of("onboarding", "career", "mutation", "disciplinary", "exit-clearance")) {
            masterPolicyService.upsertModuleToggle(sysAdminActor, new UpsertModuleToggleRequest(null, mod, true), UUID.randomUUID(), "127.0.0.1", "JUnit");
        }
    }

    private long createEmployee(String code, String nik, LocalDate joinDate, Long managerUserId) {
        return employeeService.createEmployee(
                hrActor,
                new CreateEmployeeRequest(
                        "Karyawan " + code, null, null, null, null, null,
                        nik, null, null, code.toLowerCase() + "@test.local", null,
                        companyAId, code, "PKWT", joinDate, null, payGroupAId,
                        "TER_A", "GROSS", "TK/0", null, null, null,
                        companyAId, siteAId, null, null, managerUserId, false
                ),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ).employmentId();
    }

    @Test
    void onboarding_mandatoryBlock_waivedReason_andCancelRevokesSession() {
        long empId = createEmployee("OB-01", "3174010101900001", LocalDate.of(2026, 6, 1), oldManagerUserId);
        long empPersonId = adminJdbc.queryForObject("SELECT person_id FROM hrms.employment WHERE id = ?", Long.class, empId);
        long empUserId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, person_id, username, email, password_hash, status)
                VALUES (?, ?, 'ob01_user', 'ob01_user@test.local', 'hash', 'ACTIVE') RETURNING id
                """, Long.class, tenantId, empPersonId);

        OnboardingTemplateRow tpl = onboardingService.createTemplate(
                hrActor,
                new CreateTemplateRequest(companyAId, "TPL-OB1", "Template Standar", "PKWT", List.of(
                        new TemplateItemInput("Serah Terima Laptop", null, "IT", 1, true, 1),
                        new TemplateItemInput("Briefing K3", null, "HR", 3, true, 2)
                )),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );

        OnboardingCaseDetailResponse created = onboardingService.createCase(
                hrActor,
                new CreateOnboardingCaseRequest(empId, tpl.id(), LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertEquals(2, created.tasks().size());

        // Complete blocked while mandatory task is PENDING
        assertThrows(ConflictException.class, () ->
                onboardingService.completeCase(hrActor, created.onboardingCase().id(), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // WAIVED without reason throws IllegalArgumentException
        long task1Id = created.tasks().get(0).id();
        long task2Id = created.tasks().get(1).id();
        assertThrows(IllegalArgumentException.class, () ->
                onboardingService.updateTask(hrActor, created.onboardingCase().id(), task1Id,
                        new UpdateOnboardingTaskRequest("WAIVED", "   ", null, null),
                        UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Complete task 1 as DONE and task 2 as WAIVED with reason
        onboardingService.updateTask(hrActor, created.onboardingCase().id(), task1Id,
                new UpdateOnboardingTaskRequest("DONE", null, null, "Laptop diserahkan"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        onboardingService.updateTask(hrActor, created.onboardingCase().id(), task2Id,
                new UpdateOnboardingTaskRequest("WAIVED", "Sudah ikut batch sebelumnya", null, null),
                UUID.randomUUID(), "127.0.0.1", "JUnit");

        OnboardingCaseRow completed = onboardingService.completeCase(
                hrActor, created.onboardingCase().id(), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("COMPLETED", completed.status());

        // Cancel onboarding on a second employee revokes Redis session
        long emp2Id = createEmployee("OB-02", "3174010101900002", LocalDate.of(2026, 6, 1), oldManagerUserId);
        long emp2PersonId = adminJdbc.queryForObject("SELECT person_id FROM hrms.employment WHERE id = ?", Long.class, emp2Id);
        long emp2UserId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, person_id, username, email, password_hash, status)
                VALUES (?, ?, 'ob02_user', 'ob02_user@test.local', 'hash', 'ACTIVE') RETURNING id
                """, Long.class, tenantId, emp2PersonId);
        OnboardingCaseDetailResponse case2 = onboardingService.createCase(
                hrActor,
                new CreateOnboardingCaseRequest(emp2Id, tpl.id(), LocalDate.of(2026, 6, 10), null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        OnboardingCaseRow cancelled = onboardingService.cancelCase(
                hrActor, case2.onboardingCase().id(), new CancelOnboardingRequest("Batal bergabung"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("CANCELLED", cancelled.status());
        verify(sessionRegistryMock, atLeastOnce()).revokeAllUserSessions(tenantId, emp2UserId);
    }

    @Test
    void disciplinary_and_career_spEffects_andScheduledSweep() {
        mutableNow.set(Instant.parse("2026-06-10T02:00:00Z"));
        long empId = createEmployee("CR-01", "3174010101900003", LocalDate.of(2026, 1, 1), oldManagerUserId);

        long spBlockPolicyId = adminJdbc.queryForObject("""
                INSERT INTO hrms.disciplinary_level_policy
                (tenant_id, company_id, level_code, level_name, validity_months, promotion_effect, salary_effect, mutation_effect, bonus_effect)
                VALUES (?, ?, 'SP2', 'Surat Peringatan 2', 3, 'BLOCK', 'WARN', 'NONE', 'NONE')
                RETURNING id
                """, Long.class, tenantId, companyAId);

        // CLIENT_SUPERVISOR cannot issue or list SP
        assertThrows(AccessDeniedException.class, () ->
                disciplinaryService.issue(clientSupActor,
                        new IssueDisciplinaryRequest(empId, spBlockPolicyId, LocalDate.of(2026, 6, 10), null, "Mangkir", null),
                        UUID.randomUUID(), "127.0.0.1", "JUnit"));

        DisciplinaryRecordRow sp = disciplinaryService.issue(
                hrActor,
                new IssueDisciplinaryRequest(empId, spBlockPolicyId, LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 10), "Pelanggaran SOP", null),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("ACTIVE", sp.status());
        assertEquals(LocalDate.of(2026, 9, 9), sp.endDate());

        // effectiveDate < joinDate rejected
        assertThrows(IllegalArgumentException.class, () ->
                careerService.create(hrActor,
                        new CreateCareerChangeRequest(empId, "PROMOTION", LocalDate.of(2025, 12, 31),
                                null, null, "G3", null, "SK-1", null, null, null),
                        UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Active SP2 blocks PROMOTION
        assertThrows(ConflictException.class, () ->
                careerService.create(hrActor,
                        new CreateCareerChangeRequest(empId, "PROMOTION", LocalDate.of(2026, 6, 15),
                                null, null, "G3", null, "SK-2", null, null, null),
                        UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Revoke SP2, then schedule future PROMOTION
        DisciplinaryRecordRow revoked = disciplinaryService.revoke(
                hrActor, sp.id(), new RevokeDisciplinaryRequest("Dibatalkan setelah klarifikasi"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("REVOKED", revoked.status());

        CareerHistoryRow scheduled = careerService.create(
                hrActor,
                new CreateCareerChangeRequest(empId, "PROMOTION", LocalDate.of(2026, 6, 20),
                        null, null, "G3", "PKWTT", "SK-OK-1", null, null, "Promosi terjadwal"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("SCHEDULED", scheduled.status());
        assertEquals(1, scheduled.sequenceNo());

        // Advance clock to 2026-06-20 -> ShedLock job applies SCHEDULED career
        mutableNow.set(Instant.parse("2026-06-20T03:00:00Z"));
        scheduledJobs.runHourlySweep();

        List<CareerHistoryRow> afterSweep = careerService.list(hrActor, companyAId, empId, "APPLIED", 0, 10);
        assertEquals(1, afterSweep.size());
        assertEquals("SK-OK-1", afterSweep.getFirst().skNumber());
    }

    @Test
    void mutation_midMonthSplit_andPendingApprovalReroute() {
        mutableNow.set(Instant.parse("2026-06-10T02:00:00Z"));
        long empId = createEmployee("MT-01", "3174010101900004", LocalDate.of(2026, 1, 1), oldManagerUserId);

        // Insert a PENDING leave_request + approval_step assigned to oldManagerUserId
        long leaveTypeId = adminJdbc.queryForObject("""
                INSERT INTO hrms.leave_type (tenant_id, code, name, behavior_category)
                VALUES (?, 'ANNUAL-W3', 'Cuti Tahunan', 'QUOTA_PAID') RETURNING id
                """, Long.class, tenantId);
        long leaveReqId = adminJdbc.queryForObject("""
                INSERT INTO hrms.leave_request
                (tenant_id, employment_id, leave_type_id, start_date, end_date, total_days, status, reason)
                VALUES (?, ?, ?, '2026-07-01', '2026-07-02', 2.00, 'PENDING', 'Urusan keluarga') RETURNING id
                """, Long.class, tenantId, empId, leaveTypeId);
        adminJdbc.update("""
                INSERT INTO hrms.approval_step
                (tenant_id, entity_type, entity_id, level, assigned_approver_user_id, status)
                VALUES (?, 'LEAVE_REQUEST', ?, 1, ?, 'PENDING')
                """, tenantId, leaveReqId, oldManagerUserId);

        MutationRequestRow mut = mutationService.create(
                hrActor,
                new CreateMutationRequest(
                        empId, "CLIENT_PLACEMENT", LocalDate.of(2026, 6, 15),
                        companyBId, null, null, null, newManagerUserId,
                        "REROUTE_TO_NEW_MANAGER", null, "Penempatan klien B tengah bulan"
                ),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertEquals("SCHEDULED", mut.status());

        // Second SCHEDULED mutation conflicts
        assertThrows(ConflictException.class, () ->
                mutationService.create(hrActor,
                        new CreateMutationRequest(
                                empId, "INTERNAL", LocalDate.of(2026, 6, 25),
                                companyAId, null, null, null, newManagerUserId,
                                "REROUTE_TO_NEW_MANAGER", null, null
                        ),
                        UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Advance clock to 2026-06-15 -> ShedLock job splits assignment & reroutes PENDING approval
        mutableNow.set(Instant.parse("2026-06-15T04:00:00Z"));
        scheduledJobs.runHourlySweep();

        AssignmentRow activeAfter = rlsService.executeInTenantTransaction(tenantId, () ->
                employeeRepository.findActivePrimaryAssignment(tenantId, empId).orElseThrow());
        assertEquals(companyBId, activeAfter.workCompanyId());
        assertEquals(LocalDate.of(2026, 6, 15), activeAfter.validFrom());

        Long reroutedApprover = adminJdbc.queryForObject("""
                SELECT assigned_approver_user_id FROM hrms.approval_step
                WHERE entity_type = 'LEAVE_REQUEST' AND entity_id = ? AND level = 1
                """, Long.class, leaveReqId);
        assertEquals(newManagerUserId, reroutedApprover);
    }

    @Test
    void exitClearance_hardBlock_override_andScheduledAccessRevocation() {
        mutableNow.set(Instant.parse("2026-06-10T02:00:00Z"));
        long empId = createEmployee("EX-01", "3174010101900005", LocalDate.of(2026, 1, 1), oldManagerUserId);
        long empPersonId = adminJdbc.queryForObject("SELECT person_id FROM hrms.employment WHERE id = ?", Long.class, empId);
        long empUserId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, person_id, username, email, password_hash, status)
                VALUES (?, ?, 'ex01_user', 'ex01_user@test.local', 'hash', 'ACTIVE') RETURNING id
                """, Long.class, tenantId, empPersonId);

        adminJdbc.update("""
                INSERT INTO hrms.exit_clearance_template (tenant_id, company_id, unit_code, item_name, owner_role, is_mandatory)
                VALUES (?, ?, 'PERUSAHAAN_KLIEN', 'Kembalikan ID Card Klien', 'CLIENT_SUPERVISOR', true)
                """, tenantId, companyAId);

        ExitCaseDetailResponse exitDetail = exitClearanceService.createExitCase(
                hrActor,
                new CreateExitCaseRequest(
                        empId, "RESIGNATION", LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 12),
                        "Pindah domisili", "personal@example.com", true, null
                ),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertFalse(exitDetail.items().isEmpty());
        assertTrue(exitDetail.items().stream().anyMatch(i -> i.isClientClearance()));

        // HARD_BLOCK when mandatory item is still PENDING
        assertThrows(ConflictException.class, () ->
                exitClearanceService.closeCase(hrActor, exitDetail.exitCase().id(),
                        new CloseExitCaseRequest(null, null), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // HR_ADMIN cannot emergency override
        assertThrows(AccessDeniedException.class, () ->
                exitClearanceService.closeCase(hrActor, exitDetail.exitCase().id(),
                        new CloseExitCaseRequest("Darurat", null), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // SYSTEM_ADMIN can emergency override and close
        ExitCaseRow closed = exitClearanceService.closeCase(
                sysAdminActor, exitDetail.exitCase().id(),
                new CloseExitCaseRequest("Override darurat direksi", null),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("CLOSED", closed.status());
        verify(sessionRegistryMock, atLeastOnce()).revokeAllUserSessions(tenantId, empUserId);

        // Second employee: scheduled access revocation after last_working_day
        long emp2Id = createEmployee("EX-02", "3174010101900006", LocalDate.of(2026, 1, 1), oldManagerUserId);
        long emp2PersonId = adminJdbc.queryForObject("SELECT person_id FROM hrms.employment WHERE id = ?", Long.class, emp2Id);
        long emp2UserId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, person_id, username, email, password_hash, status)
                VALUES (?, ?, 'ex02_user', 'ex02_user@test.local', 'hash', 'ACTIVE') RETURNING id
                """, Long.class, tenantId, emp2PersonId);
        exitClearanceService.createExitCase(
                hrActor,
                new CreateExitCaseRequest(
                        emp2Id, "RESIGNATION", LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 12),
                        "Resign normal", "p2@example.com", true, null
                ),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );

        mutableNow.set(Instant.parse("2026-06-13T01:00:00Z"));
        scheduledJobs.runHourlySweep();
        verify(sessionRegistryMock, atLeastOnce()).revokeAllUserSessions(tenantId, emp2UserId);
    }
}
