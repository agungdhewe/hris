package hris.hrms.masterpolicy;

import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.PiiMaskingSerializer;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.masterpolicy.domain.MasterPolicyModels.*;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.*;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.masterpolicy.service.MasterOrgService;
import hris.hrms.masterpolicy.service.MasterPolicyService;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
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
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration test QA {@code master-policy} pada PostgreSQL 18 asli (Testcontainers)
 * dengan role non-superuser {@code hrms_app} ({@code NOBYPASSRLS}).
 */
@Testcontainers(disabledWithoutDocker = true)
class MasterPolicyIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    private static MasterOrgService orgService;
    private static MasterPolicyService policyService;
    private static ModuleAccessService moduleAccessService;
    private static AtomicBoolean lockPeriodFlag;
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
        JdbcTemplate appJdbc = new JdbcTemplate(appDs);
        TenantRlsService rlsService = new TenantRlsService(appJdbc, new TransactionTemplate(new JdbcTransactionManager(appDs)));
        Clock clock = Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC);
        ObjectMapper objectMapper = new ObjectMapper();
        PiiMaskingSerializer serializer = new PiiMaskingSerializer(objectMapper);

        lockPeriodFlag = new AtomicBoolean(false);
        PeriodLockChecker lockChecker = (tid, cid, date) -> lockPeriodFlag.get();

        MasterPolicyRepository repo = new MasterPolicyRepository(appJdbc);
        IdempotencyService idempotency = new IdempotencyService(appJdbc, clock);
        AuditLogService audit = new AuditLogService(appJdbc, serializer);

        moduleAccessService = new ModuleAccessService(repo, rlsService);
        orgService = new MasterOrgService(repo, rlsService, idempotency, audit, lockChecker, objectMapper, clock);
        policyService = new MasterPolicyService(repo, moduleAccessService, rlsService, idempotency, audit, lockChecker, objectMapper, clock);
    }

    @Test
    void shouldVerifyOrgHierarchyInheritanceToggleLockPeriodRbacAndRls() {
        HrisSessionPrincipal sysAdminA = new HrisSessionPrincipal(1L, tenantAId, "TENANT_A", "sys_a", List.of("SYSTEM_ADMIN"), true, false);
        HrisSessionPrincipal hrAdminA = new HrisSessionPrincipal(2L, tenantAId, "TENANT_A", "hr_a", List.of("HR_ADMIN"), true, false);
        HrisSessionPrincipal payrollA = new HrisSessionPrincipal(3L, tenantAId, "TENANT_A", "pay_a", List.of("PAYROLL_OFFICER"), true, false);
        HrisSessionPrincipal auditorA = new HrisSessionPrincipal(4L, tenantAId, "TENANT_A", "aud_a", List.of("AUDITOR"), true, false);
        HrisSessionPrincipal sysAdminB = new HrisSessionPrincipal(5L, tenantBId, "TENANT_B", "sys_b", List.of("SYSTEM_ADMIN"), true, false);

        // TC-MP-P01: Company, TaxOffice, Head Office Site
        CompanyRow compA = orgService.createCompany(sysAdminA,
                new CreateCompanyRequest("PT_ALPHA", "PT Alpha Utama", "INTERNAL"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        TaxOfficeRow kppJkt = orgService.createTaxOffice(sysAdminA,
                new CreateTaxOfficeRequest(compA.id(), "KPP_JKT", "011", "KPP Madya Jakarta", "01.234.567.8-011.000", "001"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        TaxOfficeRow kppSby = orgService.createTaxOffice(sysAdminA,
                new CreateTaxOfficeRequest(compA.id(), "KPP_SBY", "611", "KPP Madya Surabaya", "01.234.567.8-611.000", "002"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");

        SiteRow siteHo = orgService.createSite(sysAdminA,
                new CreateSiteRequest(compA.id(), kppJkt.id(), "HO_JKT", "Kantor Pusat Jakarta", "Jakarta", null, "Asia/Jakarta", true),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertTrue(siteHo.headOffice());

        // TC-MP-P05: Single company & single site -> picker disembunyikan
        UiContextResponse uiSingle = policyService.getUiContext(sysAdminA);
        assertFalse(uiSingle.showCompanyPicker());
        assertFalse(uiSingle.showSitePicker());

        // TC-MP-P02 & P03: Cabang tanpa taxOfficeId mewarisi KPP Kantor Pusat; cabang Surabaya override KPP Surabaya
        SiteRow siteJkt2 = orgService.createSite(sysAdminA,
                new CreateSiteRequest(compA.id(), null, "BR_JKT2", "Cabang Jakarta 2", "Jakarta", null, "Asia/Jakarta", false),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        SiteRow siteSby = orgService.createSite(sysAdminA,
                new CreateSiteRequest(compA.id(), kppSby.id(), "BR_SBY", "Cabang Surabaya", "Surabaya", null, "Asia/Jakarta", false),
                UUID.randomUUID(), "127.0.0.1", "JUnit");

        assertEquals("KPP_JKT", orgService.resolveEffectiveTaxOffice(sysAdminA, siteJkt2.id()).taxOfficeCode());
        assertEquals("KPP_SBY", orgService.resolveEffectiveTaxOffice(sysAdminA, siteSby.id()).taxOfficeCode());

        // TC-MP-P07: Pindah is_head_office secara atomik
        SiteRow updatedJkt2 = orgService.updateSite(sysAdminA, siteJkt2.id(),
                new UpdateSiteRequest(kppJkt.id(), "Cabang Jakarta 2 (HO)", "Jakarta", null, "Asia/Jakarta", true, siteJkt2.version()),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertTrue(updatedJkt2.headOffice());
        long hoCount = orgService.listSites(sysAdminA, compA.id(), "id", "ASC", 0, 20).stream()
                .filter(SiteRow::headOffice).count();
        assertEquals(1L, hoCount);

        // TC-MP-N01: Timezone invalid ditolak 400
        assertThrows(IllegalArgumentException.class, () -> orgService.createSite(sysAdminA,
                new CreateSiteRequest(compA.id(), null, "BAD_TZ", "Bad", "Jakarta", null, "WIB/Jakarta", false),
                UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // TC-MP-P04 & N03: Module Toggle Payroll Only
        policyService.upsertModuleToggle(sysAdminA, new UpsertModuleToggleRequest(null, "leave", false),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertThrows(AccessDeniedException.class, () -> moduleAccessService.requireModuleEnabled(tenantAId, compA.id(), "leave"));
        assertDoesNotThrow(() -> moduleAccessService.requireModuleEnabled(tenantAId, compA.id(), "payroll"));

        // TC-MP-P08: PayGroup pay_day = 31 pada Februari
        policyService.createPayGroup(payrollA,
                new CreatePayGroupRequest(compA.id(), "PG_BULANAN", "Bulanan", "MONTHLY", 20, 31, "PREVIOUS_WORKDAY"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals(LocalDate.of(2026, 2, 28), MasterPolicyService.resolveEffectivePayDate(YearMonth.of(2026, 2), 31));

        // TC-MP-P02 & E03: Policy hierarkis + Optimistic Locking
        PolicySettingRow globalPol = policyService.upsertPolicySetting(sysAdminA,
                new UpsertPolicySettingRequest(null, null, null, "attendance_cutoff_day", Map.of("day", 20), LocalDate.of(2026, 1, 1), null),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        String resolvedJson = policyService.resolveEffectivePolicy(sysAdminA, compA.id(), siteSby.id(), null, "attendance_cutoff_day", LocalDate.of(2026, 12, 31)).policyValueJson();
        assertEquals("{\"day\":20}", resolvedJson.replace(" ", ""));

        // Optimistic lock conflict dengan version lama
        policyService.updatePolicySettingWithVersion(sysAdminA, globalPol.id(),
                new UpsertPolicySettingRequest(null, null, null, "attendance_cutoff_day", Map.of("day", 25), LocalDate.of(2026, 1, 1), 0),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertThrows(ConflictException.class, () -> policyService.updatePolicySettingWithVersion(sysAdminA, globalPol.id(),
                new UpsertPolicySettingRequest(null, null, null, "attendance_cutoff_day", Map.of("day", 22), LocalDate.of(2026, 1, 1), 0),
                UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // TC-MP-N05 & N06: Escalation tanpa penerima & secret key terlarang
        assertThrows(IllegalArgumentException.class, () -> policyService.upsertPolicySetting(sysAdminA,
                new UpsertPolicySettingRequest(null, null, null, "sla_escalation", Map.of("escalationEnabled", true, "escalationRecipients", List.of()), LocalDate.of(2026, 1, 1), null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"));
        assertThrows(IllegalArgumentException.class, () -> policyService.upsertPolicySetting(sysAdminA,
                new UpsertPolicySettingRequest(null, null, null, "smtp_password", Map.of("v", "secret"), LocalDate.of(2026, 1, 1), null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // TC-MP-E04 & N04: Soft delete holiday lalu tambah ulang + lock period rejection
        HolidayRow hol = policyService.createHoliday(hrAdminA,
                new CreateHolidayRequest(null, null, LocalDate.of(2026, 8, 17), "NATIONAL", "HUT RI"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        policyService.softDeleteHoliday(hrAdminA, hol.id(), new DeactivateRequest("Koreksi jadwal"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertDoesNotThrow(() -> policyService.createHoliday(hrAdminA,
                new CreateHolidayRequest(null, null, LocalDate.of(2026, 8, 17), "NATIONAL", "HUT RI (Revisi)"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"));

        lockPeriodFlag.set(true);
        assertThrows(ConflictException.class, () -> policyService.createHoliday(hrAdminA,
                new CreateHolidayRequest(compA.id(), null, LocalDate.of(2026, 12, 25), "NATIONAL", "Natal"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"));
        lockPeriodFlag.set(false);

        // TC-MP-E01: Idempotency replay & conflict
        UUID idemKey = UUID.randomUUID();
        SiteUmkRow umk1 = orgService.addSiteUmk(hrAdminA, siteHo.id(),
                new CreateSiteUmkRequest(new BigDecimal("5067381.00"), LocalDate.of(2026, 1, 1)),
                idemKey, "127.0.0.1", "JUnit");
        SiteUmkRow umkReplay = orgService.addSiteUmk(hrAdminA, siteHo.id(),
                new CreateSiteUmkRequest(new BigDecimal("5067381.00"), LocalDate.of(2026, 1, 1)),
                idemKey, "127.0.0.1", "JUnit");
        assertEquals(umk1.id(), umkReplay.id());
        assertThrows(ConflictException.class, () -> orgService.addSiteUmk(hrAdminA, siteHo.id(),
                new CreateSiteUmkRequest(new BigDecimal("9999999.00"), LocalDate.of(2026, 1, 1)),
                idemKey, "127.0.0.1", "JUnit"));

        // TC-MP-R01, R02, R03, R05, R06: RLS lintas tenant, RBAC & SQLi ORDER BY whitelist
        assertThrows(ResourceNotFoundException.class, () -> orgService.getCompany(sysAdminB, compA.id()));
        assertThrows(AccessDeniedException.class, () -> policyService.upsertModuleToggle(hrAdminA,
                new UpsertModuleToggleRequest(null, "payroll", false), UUID.randomUUID(), "127.0.0.1", "JUnit"));
        assertThrows(AccessDeniedException.class, () -> policyService.upsertDisciplinaryPolicy(payrollA,
                new UpsertDisciplinaryLevelPolicyRequest(null, "SP1", "SP 1", 6, "NONE", "NONE", "NONE", "NONE", false),
                UUID.randomUUID(), "127.0.0.1", "JUnit"));
        assertThrows(AccessDeniedException.class, () -> orgService.createCompany(auditorA,
                new CreateCompanyRequest("AUD", "Aud", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit"));
        assertThrows(IllegalArgumentException.class, () -> orgService.listSites(sysAdminA, compA.id(), "id;DROP TABLE site--", "ASC", 0, 10));
    }
}
