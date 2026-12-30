package hris.hrms.profile;

import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.PiiMaskingSerializer;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.repository.AuthRepository;
import hris.hrms.auth.service.PasswordPolicyValidator;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.HrisAppProperties;
import hris.hrms.config.HrisAppProperties.InfoProperties;
import hris.hrms.employee.port.DocumentStoragePort;
import hris.hrms.employee.port.MalwareScannerPort;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateCompanyRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UiContextResponse;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.masterpolicy.service.MasterOrgService;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.masterpolicy.service.UiContextService;
import hris.hrms.profile.dto.ProfileDtos.ChangePasswordRequest;
import hris.hrms.profile.dto.ProfileDtos.ProfilePhotoUploadResponse;
import hris.hrms.profile.dto.ProfileDtos.ProfileResponse;
import hris.hrms.profile.repository.ProfileRepository;
import hris.hrms.profile.service.ProfileService;
import hris.hrms.tenancy.TenantRlsService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class ProfileAndUiContextIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    static JdbcTemplate adminJdbc;
    static UiContextService uiContextService;
    static ProfileService profileService;
    static MasterOrgService masterOrgService;
    static PasswordEncoder passwordEncoder;
    static long tenantId;
    static long companyAId;
    static long companyBId;
    static HrisSessionPrincipal tenantAdminActor;
    static HrisSessionPrincipal companyAPayrollActor;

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
        HrisAppProperties props = new HrisAppProperties(null, null, new InfoProperties("HRIS Custom", "1.2.3"));
        passwordEncoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

        masterOrgService = new MasterOrgService(mpRepo, rls, idempotency, audit, noLock, mapper, fixedClock);
        uiContextService = new UiContextService(mpRepo, moduleAccess, rls, props);

        Map<String, byte[]> inMemStorage = new ConcurrentHashMap<>();
        DocumentStoragePort storagePort = new DocumentStoragePort() {
            @Override public void putObject(String storageKey, byte[] content, String contentType) { inMemStorage.put(storageKey, content); }
            @Override public java.io.InputStream getObjectStream(String storageKey) { return new ByteArrayInputStream(inMemStorage.get(storageKey)); }
            @Override public void deleteObject(String storageKey) { inMemStorage.remove(storageKey); }
        };
        MalwareScannerPort scanner = (bytes, mime) -> MalwareScannerPort.ScanStatus.CLEAN;

        profileService = new ProfileService(
                new ProfileRepository(appJdbc),
                new AuthRepository(appJdbc),
                new EmployeeRepository(appJdbc),
                uiContextService,
                new PasswordPolicyValidator(props),
                passwordEncoder,
                storagePort,
                scanner,
                rls,
                idempotency,
                audit,
                mapper,
                fixedClock
        );

        tenantId = adminJdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TEN-PROF', 'Tenant Profile') RETURNING id", Long.class);
        String initialHash = passwordEncoder.encode("OldPass@12345");
        long adminUserId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status)
                VALUES (?, 'prof_admin', 'prof_admin@test.local', ?, 'ACTIVE') RETURNING id
                """, Long.class, tenantId, initialHash);
        long payrollUserId = adminJdbc.queryForObject("""
                INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status)
                VALUES (?, 'prof_pay', 'prof_pay@test.local', ?, 'ACTIVE') RETURNING id
                """, Long.class, tenantId, initialHash);

        tenantAdminActor = new HrisSessionPrincipal(adminUserId, tenantId, "TEN-PROF", "prof_admin", List.of("SYSTEM_ADMIN"), true, false);
        companyAPayrollActor = new HrisSessionPrincipal(payrollUserId, tenantId, "TEN-PROF", "prof_pay", List.of("PAYROLL_OFFICER"), true, false);

        companyAId = masterOrgService.createCompany(tenantAdminActor, new CreateCompanyRequest("CMP-A", "PT Alpha", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();
        companyBId = masterOrgService.createCompany(tenantAdminActor, new CreateCompanyRequest("CMP-B", "PT Beta", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit").id();

        adminJdbc.update("""
                INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type, is_active)
                VALUES (?, ?, 'SYSTEM_ADMIN', 'TENANT', true)
                """, tenantId, adminUserId);
        adminJdbc.update("""
                INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type, scope_company_id, is_active)
                VALUES (?, ?, 'PAYROLL_OFFICER', 'EMPLOYER_COMPANY', ?, true)
                """, tenantId, payrollUserId, companyAId);
    }

    @Test
    void uiContext_returnsAppInfoAndEnforcesCompanyScopingAntiIdor() {
        UiContextResponse adminCtx = uiContextService.getUiContext(tenantAdminActor, null);
        assertEquals("HRIS Custom", adminCtx.appTitle());
        assertEquals("1.2.3", adminCtx.appVersion());
        assertEquals(2, adminCtx.companyCount());
        assertEquals(companyAId, adminCtx.activeCompanyId());
        assertTrue(adminCtx.showCompanyPicker());
        assertEquals("prof_admin", adminCtx.user().username());

        // Scoped user only sees companyA and cannot switch to companyB (IDOR blocked)
        UiContextResponse payCtx = uiContextService.getUiContext(companyAPayrollActor, null);
        assertEquals(1, payCtx.companyCount());
        assertFalse(payCtx.showCompanyPicker());
        assertEquals(companyAId, payCtx.activeCompanyId());
        assertThrows(AccessDeniedException.class, () -> uiContextService.getUiContext(companyAPayrollActor, companyBId));
    }

    @Test
    void profile_changePassword_andUploadStreamPhoto() throws Exception {
        ProfileResponse initial = profileService.getProfile(tenantAdminActor, null);
        assertFalse(initial.hasProfilePhoto());
        assertEquals(companyAId, initial.activeCompanyId());

        // Wrong current password rejected
        assertThrows(IllegalArgumentException.class, () ->
                profileService.changePassword(tenantAdminActor,
                        new ChangePasswordRequest("WrongPass@1234", "NewStrongPass@12", "NewStrongPass@12"),
                        UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Short password (<12 for SYSTEM_ADMIN) rejected
        assertThrows(IllegalArgumentException.class, () ->
                profileService.changePassword(tenantAdminActor,
                        new ChangePasswordRequest("OldPass@12345", "Short@12", "Short@12"),
                        UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Valid change password
        profileService.changePassword(tenantAdminActor,
                new ChangePasswordRequest("OldPass@12345", "NewStrongPass@2026", "NewStrongPass@2026"),
                UUID.randomUUID(), "127.0.0.1", "JUnit");

        // Reject spoofed exe bytes
        byte[] exeBytes = new byte[]{0x4D, 0x5A, 0x00, 0x00};
        assertThrows(IllegalArgumentException.class, () ->
                profileService.uploadProfilePhoto(tenantAdminActor, "avatar.jpg", exeBytes, UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Accept valid JPEG magic bytes
        byte[] jpegBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
        ProfilePhotoUploadResponse uploaded = profileService.uploadProfilePhoto(
                tenantAdminActor, "avatar.jpg", jpegBytes, UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals("image/jpeg", uploaded.mimeType());
        assertEquals("CLEAN", uploaded.scanStatus());

        ProfileResponse afterPhoto = profileService.getProfile(tenantAdminActor, null);
        assertTrue(afterPhoto.hasProfilePhoto());

        var stream = profileService.streamProfilePhoto(tenantAdminActor);
        assertArrayEquals(jpegBytes, stream.stream().readAllBytes());
    }
}
