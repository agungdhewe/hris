package hris.hrms.dashboard;

import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.PiiMaskingSerializer;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.SessionRegistryService;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.HrisAppProperties;
import hris.hrms.dashboard.dto.DashboardDtos.DashboardManifestResponse;
import hris.hrms.dashboard.dto.DashboardDtos.DashboardWidgetDataResponse;
import hris.hrms.dashboard.dto.DashboardDtos.WidgetPriority;
import hris.hrms.dashboard.repository.DashboardRepository;
import hris.hrms.dashboard.service.DashboardService;
import hris.hrms.dashboard.service.DashboardWidgetProvider;
import hris.hrms.dashboard.service.widget.*;
import hris.hrms.employee.dto.EmployeeDtos.CreateEmployeeRequest;
import hris.hrms.employee.repository.EmployeeRepository;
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
import hris.hrms.masterpolicy.service.UiContextService;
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
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@Testcontainers(disabledWithoutDocker = true)
class DashboardIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    static JdbcTemplate adminJdbc;
    static DashboardService dashboardService;
    static MasterOrgService masterOrgService;
    static MasterPolicyService masterPolicyService;
    static EmployeeService employeeService;

    static long tenantAId;
    static long tenantBId;
    static long companyAId;
    static long companyBId;
    static long siteAId;
    static long siteBId;
    static long payGroupAId;
    static HrisSessionPrincipal sysAdminA;
    static HrisSessionPrincipal payrollA;
    static HrisSessionPrincipal auditorA;
    static HrisSessionPrincipal clientSupB;
    static HrisSessionPrincipal employeeA;
    static HrisSessionPrincipal sysAdminB;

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
        TenantRlsService rls = new TenantRlsService(appJdbc, new TransactionTemplate(new JdbcTransactionManager(appDs)));

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-30T10:00:00Z"), ZoneOffset.UTC);
        ObjectMapper mapper = new ObjectMapper();
        AuditLogService audit = new AuditLogService(appJdbc, new PiiMaskingSerializer(mapper));
        IdempotencyService idempotency = new IdempotencyService(appJdbc, fixedClock);
        MasterPolicyRepository mpRepo = new MasterPolicyRepository(appJdbc);
        ModuleAccessService moduleAccess = new ModuleAccessService(mpRepo, rls);
        PeriodLockChecker noLock = (t, c, d) -> false;
        HrisAppProperties props = new HrisAppProperties(null, null, null);

        String keyB64 = Base64.getEncoder().encodeToString("0123456789ABCDEF0123456789ABCDEF".getBytes());
        FieldCryptoService crypto = new FieldCryptoService(new FieldCryptoProperties(
                true, "v1", Map.of("v1", keyB64), "v1", Map.of("v1", keyB64),
                false, false, "http://localhost:9000", "ap-southeast-1", "hris-private-docs", "", ""
        ), appJdbc);

        masterOrgService = new MasterOrgService(mpRepo, rls, idempotency, audit, noLock, mapper, fixedClock);
        masterPolicyService = new MasterPolicyService(mpRepo, moduleAccess, rls, idempotency, audit, noLock, mapper, fixedClock);
        employeeService = new EmployeeService(
                new EmployeeRepository(appJdbc), rls, crypto, idempotency, audit, moduleAccess, noLock,
                mock(SessionRegistryService.class), mapper, fixedClock);

        UiContextService uiCtx = new UiContextService(mpRepo, moduleAccess, rls, props);
        DashboardRepository dashRepo = new DashboardRepository(appJdbc);
        AdminDashboardWidgets adminW = new AdminDashboardWidgets();
        PayrollDashboardWidgets payW = new PayrollDashboardWidgets();
        AuditorDashboardWidgets audW = new AuditorDashboardWidgets();
        ManagerAndPicDashboardWidgets mgrPicW = new ManagerAndPicDashboardWidgets();
        ClientSupervisorDashboardWidgets clientW = new ClientSupervisorDashboardWidgets();
        EmployeeDashboardWidgets empW = new EmployeeDashboardWidgets();

        List<DashboardWidgetProvider> widgets = List.of(
                adminW.adminEmployeesSummaryWidget(dashRepo),
                adminW.adminLeavesSummaryWidget(dashRepo),
                adminW.adminOnboardingSummaryWidget(dashRepo),
                adminW.adminExitSummaryWidget(dashRepo),
                adminW.adminInvitesSummaryWidget(dashRepo),
                adminW.adminLeaveHighlightsWidget(dashRepo),
                adminW.adminQuickLinksWidget(),
                payW.payrollPeriodStatusWidget(dashRepo),
                payW.payrollRunsSummaryWidget(dashRepo),
                payW.payrollPayGroupEmployeesWidget(dashRepo),
                payW.payrollRecentRunsWidget(dashRepo),
                payW.payrollQuickLinksWidget(),
                audW.auditorEvents7dWidget(dashRepo, fixedClock),
                audW.auditorSensitive7dWidget(dashRepo, fixedClock),
                audW.auditorRecentLogsWidget(dashRepo),
                mgrPicW.managerTeamSummaryWidget(dashRepo),
                mgrPicW.managerPendingApprovalsWidget(dashRepo),
                mgrPicW.managerUnitOnboardingWidget(dashRepo),
                mgrPicW.managerUnitExitWidget(dashRepo),
                mgrPicW.unitPicOnboardingWidget(dashRepo),
                mgrPicW.unitPicExitWidget(dashRepo),
                mgrPicW.unitPicTaskHighlightsWidget(dashRepo),
                clientW.clientPlacementsSummaryWidget(dashRepo),
                clientW.clientShiftsSummaryWidget(dashRepo, fixedClock),
                clientW.clientExitClearanceWidget(dashRepo),
                clientW.clientPlacementHighlightsWidget(dashRepo),
                empW.employeeLeaveBalanceWidget(dashRepo, fixedClock),
                empW.employeeNextShiftWidget(dashRepo, fixedClock),
                empW.employeeTodayAttendanceWidget(dashRepo, fixedClock),
                empW.employeeRecentLeavesWidget(dashRepo),
                empW.employeeQuickLinksWidget()
        );
        dashboardService = new DashboardService(widgets, uiCtx, rls);

        tenantAId = adminJdbc.queryForObject("INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TEN-DA', 'Tenant A') RETURNING id", Long.class);
        tenantBId = adminJdbc.queryForObject("INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TEN-DB', 'Tenant B') RETURNING id", Long.class);

        long uAdminA = insertUser(tenantAId, "da_admin", null);
        long uPayA = insertUser(tenantAId, "da_pay", null);
        long uAudA = insertUser(tenantAId, "da_aud", null);
        long uClientB = insertUser(tenantAId, "da_client", null);
        long uAdminB = insertUser(tenantBId, "db_admin", null);

        sysAdminA = new HrisSessionPrincipal(uAdminA, tenantAId, "TEN-DA", "da_admin", List.of("SYSTEM_ADMIN"), true, false);
        payrollA = new HrisSessionPrincipal(uPayA, tenantAId, "TEN-DA", "da_pay", List.of("PAYROLL_OFFICER"), true, false);
        auditorA = new HrisSessionPrincipal(uAudA, tenantAId, "TEN-DA", "da_aud", List.of("AUDITOR"), true, false);
        clientSupB = new HrisSessionPrincipal(uClientB, tenantAId, "TEN-DA", "da_client", List.of("CLIENT_SUPERVISOR"), true, false);
        sysAdminB = new HrisSessionPrincipal(uAdminB, tenantBId, "TEN-DB", "db_admin", List.of("SYSTEM_ADMIN"), true, false);

        companyAId = masterOrgService.createCompany(sysAdminA, new CreateCompanyRequest("CMP-A", "PT Sumber", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        companyBId = masterOrgService.createCompany(sysAdminA, new CreateCompanyRequest("CMP-B", "PT Klien", "CLIENT"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        siteAId = masterOrgService.createSite(sysAdminA, new CreateSiteRequest(companyAId, null, "S-A", "Site A", "Jakarta", null, "Asia/Jakarta", true), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        siteBId = masterOrgService.createSite(sysAdminA, new CreateSiteRequest(companyBId, null, "S-B", "Site B", "Bandung", null, "Asia/Jakarta", true), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        payGroupAId = masterPolicyService.createPayGroup(sysAdminA, new CreatePayGroupRequest(companyAId, "PG-A", "Monthly", "MONTHLY", 20, 25, "PREVIOUS_WORKDAY"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();

        insertRole(tenantAId, uAdminA, "SYSTEM_ADMIN", "TENANT", null);
        insertRole(tenantAId, uPayA, "PAYROLL_OFFICER", "EMPLOYER_COMPANY", companyAId);
        insertRole(tenantAId, uAudA, "AUDITOR", "TENANT", null);
        insertRole(tenantAId, uClientB, "CLIENT_SUPERVISOR", "WORK_COMPANY", companyBId);
        insertRole(tenantBId, uAdminB, "SYSTEM_ADMIN", "TENANT", null);

        var emp = employeeService.createEmployee(
                sysAdminA,
                new CreateEmployeeRequest(
                        "Dewi Penempatan", null, null, null, null, null,
                        "3174010101900111", null, null, "dewi.d@test.local", null,
                        companyAId, "EMP-D1", "PERMANENT", LocalDate.of(2026, 1, 1), null, payGroupAId,
                        "PERMANENT", "GROSS", "TK/0", "BCA", "Dewi", "99887766",
                        companyBId, siteBId, null, null, null, false
                ),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        long empPersonId = adminJdbc.queryForObject("SELECT person_id FROM hrms.employment WHERE id = ?", Long.class, emp.employmentId());
        long uEmpA = insertUser(tenantAId, "da_emp", empPersonId);
        insertRole(tenantAId, uEmpA, "EMPLOYEE", "OWN", null);
        employeeA = new HrisSessionPrincipal(uEmpA, tenantAId, "TEN-DA", "da_emp", List.of("EMPLOYEE"), true, false);
    }

    private static long insertUser(long tenantId, String username, Long personId) {
        return adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, person_id, username, email, password_hash, status)
                VALUES (?, ?, ?, ?, 'hash', 'ACTIVE') RETURNING id
                """, Long.class, tenantId, personId, username, username + "@test.local");
    }

    private static void insertRole(long tenantId, long userId, String roleCode, String scopeType, Long companyId) {
        adminJdbc.update("""
                INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type, scope_company_id, is_active)
                VALUES (?, ?, ?, ?, ?, true)
                """, tenantId, userId, roleCode, scopeType, companyId);
    }

    @Test
    void manifestAndWidgets_enforceRoleWhitelist_antiIdor_rls_andModuleToggle() {
        // 1. Manifest for SYSTEM_ADMIN contains HIGH & LAZY widgets
        DashboardManifestResponse adminManifest = dashboardService.getManifest(sysAdminA, companyAId);
        assertEquals("SYSTEM_ADMIN", adminManifest.roleCode());
        assertTrue(adminManifest.widgets().stream().anyMatch(w -> "admin_employees_summary".equals(w.widgetKey()) && w.priority() == WidgetPriority.HIGH));
        assertTrue(adminManifest.widgets().stream().anyMatch(w -> "admin_leave_highlights".equals(w.widgetKey()) && w.priority() == WidgetPriority.LAZY));

        DashboardWidgetDataResponse empWidget = dashboardService.getWidgetData(sysAdminA, "admin_employees_summary", companyAId);
        assertEquals("1", empWidget.cards().getFirst().value());

        // 2. Role whitelist enforcement: CLIENT_SUPERVISOR cannot fetch payroll or admin widgets -> 403 AccessDeniedException
        assertThrows(AccessDeniedException.class, () -> dashboardService.getWidgetData(clientSupB, "payroll_runs_summary", companyBId));
        assertThrows(AccessDeniedException.class, () -> dashboardService.getWidgetData(clientSupB, "admin_employees_summary", companyBId));
        assertThrows(ResourceNotFoundException.class, () -> dashboardService.getWidgetData(clientSupB, "non_existent_widget", companyBId));

        // 3. Anti-IDOR company check & zero PII/salary for CLIENT_SUPERVISOR
        assertThrows(AccessDeniedException.class, () -> dashboardService.getManifest(clientSupB, companyAId));
        DashboardWidgetDataResponse clientWidget = dashboardService.getWidgetData(clientSupB, "client_placements_summary", companyBId);
        assertEquals("1", clientWidget.cards().getFirst().value());
        DashboardWidgetDataResponse clientHighlights = dashboardService.getWidgetData(clientSupB, "client_placement_highlights", companyBId);
        String payloadStr = clientHighlights.toString();
        assertFalse(payloadStr.contains("3174010101900111"));
        assertFalse(payloadStr.contains("99887766"));

        // 4. RLS isolation: Tenant B sees 0 employees from Tenant A
        DashboardWidgetDataResponse tenantBWidget = dashboardService.getWidgetData(sysAdminB, "admin_employees_summary", null);
        assertEquals("0", tenantBWidget.cards().getFirst().value());

        // 5. Module toggle: disabling 'leave' removes leave widgets from manifest & blocks direct widget fetch with 403
        masterPolicyService.upsertModuleToggle(sysAdminA, new UpsertModuleToggleRequest(null, "leave", false), UUID.randomUUID(), "127.0.0.1", "JUnit");
        DashboardManifestResponse noLeaveManifest = dashboardService.getManifest(sysAdminA, companyAId);
        assertTrue(noLeaveManifest.widgets().stream().noneMatch(w -> "admin_leaves_summary".equals(w.widgetKey())));
        assertThrows(AccessDeniedException.class, () -> dashboardService.getWidgetData(sysAdminA, "admin_leaves_summary", companyAId));
    }
}
