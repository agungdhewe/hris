package hris.hrms.rbac;

import hris.hrms.attendance.dto.AttendanceDtos.PunchRequest;
import hris.hrms.attendance.repository.AttendanceRepository;
import hris.hrms.attendance.service.AttendanceService;
import hris.hrms.attendance.service.AttendanceValidationStrategy;
import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.PiiMaskingSerializer;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.SessionRegistryService;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.HrisAppProperties;
import hris.hrms.employee.dto.EmployeeDtos.*;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.employee.service.EmployeeService;
import hris.hrms.masterpolicy.domain.MasterPolicyModels.*;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.*;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.masterpolicy.service.MasterOrgService;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.masterpolicy.service.UiContextService;
import hris.hrms.rbac.dto.RbacDtos.*;
import hris.hrms.rbac.repository.MenuPermissionRepository;
import hris.hrms.rbac.service.MenuPermissionService;
import hris.hrms.security.crypto.FieldCryptoProperties;
import hris.hrms.security.crypto.FieldCryptoService;
import hris.hrms.shift.repository.ShiftRepository;
import hris.hrms.tenancy.TenantRlsService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration test untuk pemisahan menu Organisasi (V8), relasi {@code employment_allowed_site} /
 * {@code employment_allowed_company}, dan Dynamic Menu RBAC pada PostgreSQL 18 ({@code hrms_app}).
 */
@Testcontainers(disabledWithoutDocker = true)
class OrgAndDynamicRbacIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    private static JdbcTemplate adminJdbc;
    private static MasterOrgService orgService;
    private static MenuPermissionService menuPermissionService;
    private static UiContextService uiContextService;
    private static EmployeeService employeeService;
    private static AttendanceService attendanceService;

    private static long tenantId;
    private static long sysAdminUserId;
    private static long hrAdminUserId;
    private static long empUserId;
    private static long company1Id;
    private static long company2Id;
    private static long primarySiteId;
    private static long allowedSiteId;
    private static long forbiddenSiteId;
    private static long employmentId;

    @BeforeAll
    static void setup() throws Exception {
        DriverManagerDataSource adminDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()
        );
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
                .replace(":'hrms_migrator_password'", "'test_hrms_mig'")
                .replace(":'ess_migrator_password'", "'test_ess_mig'")
                .replace(":'hrms_app_password'", "'test_hrms_pw'")
                .replace(":'ess_app_password'", "'test_ess_pw'");
        adminJdbc.execute(bootstrapSql);

        DriverManagerDataSource appDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), "hrms_app", "test_hrms_pw"
        );
        JdbcTemplate appJdbc = new JdbcTemplate(appDs);
        TransactionTemplate txTemplate = new TransactionTemplate(new JdbcTransactionManager(appDs));
        TenantRlsService rls = new TenantRlsService(appJdbc, txTemplate);
        ObjectMapper om = new ObjectMapper();
        Clock clock = Clock.fixed(Instant.parse("2026-06-15T02:00:00Z"), ZoneOffset.UTC);

        IdempotencyService idempotency = new IdempotencyService(appJdbc, clock);
        AuditLogService auditLog = new AuditLogService(appJdbc, new PiiMaskingSerializer(om));
        PeriodLockChecker lockChecker = (tId, cId, d) -> false;

        MasterPolicyRepository masterRepo = new MasterPolicyRepository(appJdbc);
        ModuleAccessService moduleAccess = new ModuleAccessService(masterRepo, rls);
        MenuPermissionRepository menuRepo = new MenuPermissionRepository(appJdbc);
        menuPermissionService = new MenuPermissionService(menuRepo, rls, idempotency, auditLog, om);
        orgService = new MasterOrgService(masterRepo, rls, idempotency, auditLog, lockChecker, om, clock, menuPermissionService);

        HrisAppProperties props = new HrisAppProperties(
                null,
                null,
                new HrisAppProperties.InfoProperties("HRIS Test", "1.0.0")
        );
        uiContextService = new UiContextService(masterRepo, moduleAccess, rls, props, menuPermissionService);

        FieldCryptoService crypto = new FieldCryptoService(
                new FieldCryptoProperties(
                        false,
                        "v1",
                        Map.of(),
                        "v1",
                        Map.of(),
                        false,
                        false,
                        null, null, null, null, null
                ),
                appJdbc
        );
        EmployeeRepository empRepo = new EmployeeRepository(appJdbc);
        SessionRegistryService sessionRegistry = new SessionRegistryService(new StringRedisTemplate());
        employeeService = new EmployeeService(empRepo, rls, crypto, idempotency, auditLog, moduleAccess, lockChecker, sessionRegistry, om, clock);

        AttendanceRepository attRepo = new AttendanceRepository(appJdbc);
        ShiftRepository shiftRepo = new ShiftRepository(appJdbc);
        AttendanceValidationStrategy freeValidator = new AttendanceValidationStrategy() {
            @Override
            public String methodCode() {
                return "MANUAL";
            }

            @Override
            public ValidationResult validate(long tId, PunchRequest request, Instant now) {
                return new ValidationResult(request.siteId(), null);
            }
        };
        attendanceService = new AttendanceService(
                attRepo, shiftRepo, empRepo, rls, moduleAccess, lockChecker,
                idempotency, auditLog, List.of(freeValidator), om, clock
        );

        // Seed tenant, companies, sites, pay_group, users, employment & primary assignment
        tenantId = adminJdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('V8_TENANT', 'PT V8') RETURNING id", Long.class);
        company1Id = adminJdbc.queryForObject(
                "INSERT INTO hrms.company (tenant_id, company_code, name, company_type) VALUES (?, 'COMP1', 'PT Satu', 'INTERNAL') RETURNING id",
                Long.class, tenantId);
        company2Id = adminJdbc.queryForObject(
                "INSERT INTO hrms.company (tenant_id, company_code, name, company_type) VALUES (?, 'COMP2', 'PT Dua', 'INTERNAL') RETURNING id",
                Long.class, tenantId);
        primarySiteId = adminJdbc.queryForObject(
                "INSERT INTO hrms.site (tenant_id, company_id, site_code, name, timezone, is_head_office) VALUES (?, ?, 'SITE1', 'Site Utama', 'Asia/Jakarta', true) RETURNING id",
                Long.class, tenantId, company1Id);
        allowedSiteId = adminJdbc.queryForObject(
                "INSERT INTO hrms.site (tenant_id, company_id, site_code, name, timezone, is_head_office) VALUES (?, ?, 'SITE2', 'Site Cabang', 'Asia/Jakarta', false) RETURNING id",
                Long.class, tenantId, company1Id);
        forbiddenSiteId = adminJdbc.queryForObject(
                "INSERT INTO hrms.site (tenant_id, company_id, site_code, name, timezone, is_head_office) VALUES (?, ?, 'SITE3', 'Site Terlarang', 'Asia/Jakarta', false) RETURNING id",
                Long.class, tenantId, company2Id);
        long payGroupId = adminJdbc.queryForObject(
                "INSERT INTO hrms.pay_group (tenant_id, company_id, pay_group_code, name, attendance_cutoff_day, pay_day) VALUES (?, ?, 'PG1', 'Monthly', 25, 28) RETURNING id",
                Long.class, tenantId, company1Id);

        long pSys = adminJdbc.queryForObject(
                "INSERT INTO hrms.person (tenant_id, full_name) VALUES (?, 'Sys Admin') RETURNING id", Long.class, tenantId);
        long pHr = adminJdbc.queryForObject(
                "INSERT INTO hrms.person (tenant_id, full_name) VALUES (?, 'HR Admin') RETURNING id", Long.class, tenantId);
        long pEmp = adminJdbc.queryForObject(
                "INSERT INTO hrms.person (tenant_id, full_name) VALUES (?, 'Karyawan Satu') RETURNING id", Long.class, tenantId);

        sysAdminUserId = adminJdbc.queryForObject(
                "INSERT INTO hrms.user_account (tenant_id, person_id, username, email, password_hash, status) VALUES (?, ?, 'sysadmin', 'sysadmin@v8.test', 'hash', 'ACTIVE') RETURNING id",
                Long.class, tenantId, pSys);
        hrAdminUserId = adminJdbc.queryForObject(
                "INSERT INTO hrms.user_account (tenant_id, person_id, username, email, password_hash, status) VALUES (?, ?, 'hradmin', 'hradmin@v8.test', 'hash', 'ACTIVE') RETURNING id",
                Long.class, tenantId, pHr);
        empUserId = adminJdbc.queryForObject(
                "INSERT INTO hrms.user_account (tenant_id, person_id, username, email, password_hash, status) VALUES (?, ?, 'emp1', 'emp1@v8.test', 'hash', 'ACTIVE') RETURNING id",
                Long.class, tenantId, pEmp);

        adminJdbc.update("INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type) VALUES (?, ?, 'SYSTEM_ADMIN', 'TENANT')", tenantId, sysAdminUserId);
        adminJdbc.update("INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type) VALUES (?, ?, 'HR_ADMIN', 'TENANT')", tenantId, hrAdminUserId);
        adminJdbc.update("INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type) VALUES (?, ?, 'EMPLOYEE', 'OWN')", tenantId, empUserId);

        employmentId = adminJdbc.queryForObject(
                """
                INSERT INTO hrms.employment (tenant_id, person_id, employer_company_id, employee_code, employment_type, employment_status, join_date, pay_group_id)
                VALUES (?, ?, ?, 'EMP001', 'PERMANENT', 'ACTIVE', '2026-01-01', ?)
                RETURNING id
                """,
                Long.class, tenantId, pEmp, company1Id, payGroupId);
        adminJdbc.update(
                """
                INSERT INTO hrms.assignment (tenant_id, employment_id, work_company_id, site_id, is_primary, status, valid_from)
                VALUES (?, ?, ?, ?, true, 'ACTIVE', '2026-01-01')
                """,
                tenantId, employmentId, company1Id, primarySiteId);
    }

    private static HrisSessionPrincipal actor(long userId, String username, String role) {
        return new HrisSessionPrincipal(userId, tenantId, "V8_TENANT", username, List.of(role), true, false);
    }

    @Test
    void hrAdminAllowedOnSiteAndOrgUnit_butDeniedOnCompanyMutationAndRoleAccess() {
        HrisSessionPrincipal hr = actor(hrAdminUserId, "hradmin", "HR_ADMIN");
        HrisSessionPrincipal sys = actor(sysAdminUserId, "sysadmin", "SYSTEM_ADMIN");

        // HR_ADMIN can create Site & OrgUnit + deactivate OrgUnit (NON_AKTIF)
        SiteRow site = orgService.createSite(
                hr,
                new CreateSiteRequest(company1Id, null, "SITE_HR", "Site HR", "Jakarta", "Jl Test", "Asia/Jakarta", false),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertNotNull(site);

        OrgUnitRow rootUnit = orgService.createOrgUnit(
                hr,
                new CreateOrgUnitRequest(company1Id, null, "DIR", "Direktorat"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        OrgUnitRow childUnit = orgService.createOrgUnit(
                hr,
                new CreateOrgUnitRequest(company1Id, rootUnit.id(), "IT", "Divisi IT"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );

        // Company detail includes hierarchical orgUnits tree
        CompanyDetailResponse detail = orgService.getCompanyDetail(sys, company1Id);
        assertEquals(company1Id, detail.company().id());
        assertFalse(detail.orgUnits().isEmpty());
        OrgUnitNode rootNode = detail.orgUnits().stream().filter(n -> n.id() == rootUnit.id()).findFirst().orElseThrow();
        assertEquals(1, rootNode.children().size());
        assertEquals(childUnit.id(), rootNode.children().getFirst().id());

        // Deactivate OrgUnit uses NON_AKTIF (is_active = false)
        orgService.deactivateOrgUnit(hr, childUnit.id(), new DeactivateRequest("Restrukturisasi"), UUID.randomUUID(), "127.0.0.1", "JUnit");
        Boolean activeAfter = adminJdbc.queryForObject("SELECT is_active FROM hrms.org_unit WHERE id = ?", Boolean.class, childUnit.id());
        assertEquals(Boolean.FALSE, activeAfter);

        // HR_ADMIN is denied (403) on company mutation and roleAccess admin endpoints
        assertThrows(AccessDeniedException.class, () ->
                orgService.createCompany(hr, new CreateCompanyRequest("COMP_HR", "PT HR", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit"));
        assertThrows(AccessDeniedException.class, () ->
                menuPermissionService.getAdminMatrix(hr));
    }

    @Test
    void systemAdminDynamicRoleUpdateTakesEffectImmediatelyAndAudits_andAntiLockoutRejectsSelfRevoke() {
        HrisSessionPrincipal sys = actor(sysAdminUserId, "sysadmin", "SYSTEM_ADMIN");
        HrisSessionPrincipal hr = actor(hrAdminUserId, "hradmin", "HR_ADMIN");

        // Anti-lockout: SYSTEM_ADMIN cannot revoke own canRead or canUpdate on roleAccess
        assertThrows(IllegalArgumentException.class, () -> menuPermissionService.updateAdminMatrix(
                sys,
                new UpdateRolePermissionsRequest(List.of(
                        new RoleMenuPermissionInput("SYSTEM_ADMIN", "roleAccess", false, false, false, false, false)
                )),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));

        // Grant HR_ADMIN canCreate on company dynamically
        menuPermissionService.updateAdminMatrix(
                sys,
                new UpdateRolePermissionsRequest(List.of(
                        new RoleMenuPermissionInput("HR_ADMIN", "company", true, true, false, false, false)
                )),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );

        // Takes effect immediately (cache invalidated)
        CompanyRow created = orgService.createCompany(
                hr,
                new CreateCompanyRequest("COMP_DYN", "PT Dynamic", "INTERNAL"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertEquals("COMP_DYN", created.companyCode());

        // Recorded in audit_log
        Integer auditCount = adminJdbc.queryForObject(
                "SELECT count(*) FROM hrms.audit_log WHERE tenant_id = ? AND action = 'ROLE_PERMISSIONS_UPDATED'",
                Integer.class, tenantId
        );
        assertNotNull(auditCount);
        assertTrue(auditCount >= 1);

        // Restore HR_ADMIN company permission back to false so other tests see default
        menuPermissionService.updateAdminMatrix(
                sys,
                new UpdateRolePermissionsRequest(List.of(
                        new RoleMenuPermissionInput("HR_ADMIN", "company", false, false, false, false, false)
                )),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
    }

    @Test
    void allowedSiteAndAllowedCompany_attendanceAndUiContextScoping() {
        HrisSessionPrincipal sys = actor(sysAdminUserId, "sysadmin", "SYSTEM_ADMIN");
        HrisSessionPrincipal emp = actor(empUserId, "emp1", "EMPLOYEE");

        // Outside primary & allowed_site -> rejected
        assertThrows(AccessDeniedException.class, () -> attendanceService.punch(
                emp,
                new PunchRequest(employmentId, allowedSiteId, "IN", "MANUAL", null, null, null, null, null, null, null, null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));

        // Add allowed_site for employment -> accepted
        AllowedSiteRow addedSite = employeeService.addAllowedSite(
                sys, employmentId,
                new UpsertAllowedSiteRequest(allowedSiteId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertTrue(addedSite.active());

        var log = attendanceService.punch(
                emp,
                new PunchRequest(employmentId, allowedSiteId, "IN", "MANUAL", null, null, null, null, null, null, null, null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertEquals(allowedSiteId, log.siteId());

        // Site in another company without allowed_site -> still rejected
        assertThrows(AccessDeniedException.class, () -> attendanceService.punch(
                emp,
                new PunchRequest(employmentId, forbiddenSiteId, "OUT", "MANUAL", null, null, null, null, null, null, null, null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));

        // Deactivate allowed_site (NON_AKTIF) -> future punch at allowedSiteId rejected
        employeeService.deactivateAllowedSite(
                sys, employmentId, addedSite.id(),
                new DeactivateAllowedRelationRequest("Penugasan cabang selesai"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertThrows(AccessDeniedException.class, () -> attendanceService.punch(
                emp,
                new PunchRequest(employmentId, allowedSiteId, "OUT", "MANUAL", null, null, null, null, null, null, null, null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));

        // UiContext: initially employee only sees primary company1Id
        UiContextResponse ctxBefore = uiContextService.getUiContext(emp, null);
        assertEquals(1, ctxBefore.allowedCompanies().size());
        assertEquals(company1Id, ctxBefore.allowedCompanies().getFirst().id());
        assertTrue(ctxBefore.menuPermissions().containsKey("leave"));

        // Add allowed_company company2Id -> UiContext allowedCompanies includes both
        LocalDate todayWall = LocalDate.now();
        AllowedCompanyRow addedComp = employeeService.addAllowedCompany(
                sys, employmentId,
                new UpsertAllowedCompanyRequest(company2Id, todayWall.minusDays(5), todayWall.plusDays(5)),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        UiContextResponse ctxAfter = uiContextService.getUiContext(emp, company2Id);
        assertTrue(ctxAfter.allowedCompanies().stream().anyMatch(c -> c.id() == company2Id));
        assertEquals(company2Id, ctxAfter.activeCompanyId());

        // Deactivate allowed_company -> removed from UiContext allowedCompanies
        employeeService.deactivateAllowedCompany(
                sys, employmentId, addedComp.id(),
                new DeactivateAllowedRelationRequest("Selesai"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        UiContextResponse ctxRevoked = uiContextService.getUiContext(emp, null);
        assertFalse(ctxRevoked.allowedCompanies().stream().anyMatch(c -> c.id() == company2Id));
    }
}
