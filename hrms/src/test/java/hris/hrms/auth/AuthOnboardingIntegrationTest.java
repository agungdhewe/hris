package hris.hrms.auth;

import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.PiiMaskingSerializer;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.dto.AuthDtos.ForgotPasswordRequest;
import hris.hrms.auth.dto.AuthDtos.OnboardingCompleteResponse;
import hris.hrms.auth.dto.AuthDtos.ResetPasswordRequest;
import hris.hrms.auth.dto.CreateInviteRequest;
import hris.hrms.auth.dto.InviteSummaryResponse;
import hris.hrms.auth.dto.OnboardingCompleteRequest;
import hris.hrms.auth.repository.AuthRepository;
import hris.hrms.auth.service.PasswordPolicyValidator;
import hris.hrms.auth.service.PasswordResetService;
import hris.hrms.auth.service.SessionRegistryService;
import hris.hrms.auth.service.TokenCryptoUtil;
import hris.hrms.auth.service.UserInvitationService;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.HrisAppProperties;
import hris.hrms.notification.NotificationOutboxService;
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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Integration test end-to-end untuk {@code auth-onboarding} pada PostgreSQL 18 asli (Testcontainers).
 */
@Testcontainers(disabledWithoutDocker = true)
class AuthOnboardingIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"));

    private static JdbcTemplate jdbc;
    private static TenantRlsService rlsService;
    private static UserInvitationService invitationService;
    private static PasswordResetService passwordResetService;
    private static SessionRegistryService sessionRegistryService;

    private static long tenantAId;
    private static long tenantBId;
    private static long adminAUserId;

    @BeforeAll
    static void setupSchemaAndServices() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()
        );
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE EXTENSION IF NOT EXISTS btree_gist");

        Flyway.configure()
                .dataSource(ds)
                .schemas("hrms", "public")
                .defaultSchema("hrms")
                .locations("filesystem:../shared-db/hrms/migrations")
                .load()
                .migrate();

        TransactionTemplate txTemplate = new TransactionTemplate(new JdbcTransactionManager(ds));
        rlsService = new TenantRlsService(jdbc, txTemplate);
        Clock clock = Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC);
        HrisAppProperties props = new HrisAppProperties(null, null);
        ObjectMapper objectMapper = new ObjectMapper();
        PiiMaskingSerializer serializer = new PiiMaskingSerializer(objectMapper);
        PasswordEncoder encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

        AuthRepository authRepo = new AuthRepository(jdbc);
        IdempotencyService idempotencyService = new IdempotencyService(jdbc, clock);
        NotificationOutboxService outboxService = new NotificationOutboxService(jdbc, serializer);
        AuditLogService auditLogService = new AuditLogService(jdbc, serializer);
        PasswordPolicyValidator policyValidator = new PasswordPolicyValidator(props);
        sessionRegistryService = mock(SessionRegistryService.class);

        invitationService = new UserInvitationService(
                authRepo, rlsService, idempotencyService, outboxService,
                auditLogService, policyValidator, encoder, objectMapper, props, clock
        );
        passwordResetService = new PasswordResetService(
                authRepo, rlsService, idempotencyService, outboxService,
                auditLogService, policyValidator, encoder, sessionRegistryService, props, clock
        );

        tenantAId = jdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TENANT_A', 'PT Alpha') RETURNING id",
                Long.class
        );
        tenantBId = jdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TENANT_B', 'PT Beta') RETURNING id",
                Long.class
        );

        adminAUserId = rlsService.executeInTenantTransaction(tenantAId, () -> jdbc.queryForObject(
                """
                INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status)
                VALUES (?, 'sysadmin_a', 'sysadmin@alpha.test', '$argon2id$stub', 'ACTIVE')
                RETURNING id
                """,
                Long.class,
                tenantAId
        ));
    }

    @Test
    void shouldSupportInviteResendCompleteOnboardingMfaAndPasswordResetWithRls() {
        HrisSessionPrincipal sysAdminA = new HrisSessionPrincipal(
                adminAUserId, tenantAId, "TENANT_A", "sysadmin_a", List.of("SYSTEM_ADMIN"), true, false
        );
        HrisSessionPrincipal hrAdminA = new HrisSessionPrincipal(
                adminAUserId, tenantAId, "TENANT_A", "hr_a", List.of("HR_ADMIN"), true, false
        );

        // TC-AO-R01: HR_ADMIN tidak boleh invite SYSTEM_ADMIN
        assertThrows(AccessDeniedException.class, () -> invitationService.createInvite(
                hrAdminA,
                new CreateInviteRequest(null, "blocked@alpha.test", "SYSTEM_ADMIN", "TENANT", null, null, null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));

        // TC-AO-P02: Invite non-karyawan (PAYROLL_OFFICER, personId = null)
        InviteSummaryResponse invite = invitationService.createInvite(
                sysAdminA,
                new CreateInviteRequest(null, "Payroll.User@Alpha.Test", "PAYROLL_OFFICER", "TENANT", null, null, null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertEquals("payroll.user@alpha.test", invite.email());
        assertEquals("PENDING", invite.status());

        // TC-AO-N01: Duplikat email PENDING ditolak 409
        assertThrows(ConflictException.class, () -> invitationService.createInvite(
                sysAdminA,
                new CreateInviteRequest(null, "payroll.user@alpha.test", "EMPLOYEE", "OWN", null, null, null),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));

        // Ambil URL onboarding pertama dari outbox (TC-AO-P06)
        String firstUrl = rlsService.executeInTenantTransaction(tenantAId, () -> jdbc.queryForObject(
                "SELECT payload ->> 'onboardingUrl' FROM hrms.notification_outbox WHERE event_type = 'USER_INVITATION' ORDER BY id DESC LIMIT 1",
                String.class
        ));
        String firstToken = firstUrl.substring(firstUrl.indexOf("token=") + 6);

        // Resend -> token lama gugur
        invitationService.resendInvite(sysAdminA, invite.id(), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertFalse(invitationService.validateOnboardingToken(firstToken).valid());

        String secondUrl = rlsService.executeInTenantTransaction(tenantAId, () -> jdbc.queryForObject(
                "SELECT payload ->> 'onboardingUrl' FROM hrms.notification_outbox WHERE event_type = 'USER_INVITATION' ORDER BY id DESC LIMIT 1",
                String.class
        ));
        String secondToken = secondUrl.substring(secondUrl.indexOf("token=") + 6);
        assertNotEquals(firstToken, secondToken);
        assertTrue(invitationService.validateOnboardingToken(secondToken).valid());

        // TC-AO-P03 & TC-AO-P04: Complete onboarding dengan strong password -> MFA required
        OnboardingCompleteResponse onboarded = invitationService.completeOnboarding(
                new OnboardingCompleteRequest(secondToken, "payroll_user", "StrongPass1!"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertTrue(onboarded.mfaEnrollmentRequired());

        // TC-AO-E02: Verifikasi password di DB ber-format Argon2id (bukan plaintext)
        String storedHash = rlsService.executeInTenantTransaction(tenantAId, () -> jdbc.queryForObject(
                "SELECT password_hash FROM hrms.user_account WHERE id = ?",
                String.class,
                onboarded.userId()
        ));
        assertTrue(storedHash.startsWith("$argon2id$"));

        // TC-AO-R02: Isolasi lintas tenant (Tenant B tidak bisa melihat/revoke undangan Tenant A)
        HrisSessionPrincipal adminB = new HrisSessionPrincipal(
                999L, tenantBId, "TENANT_B", "admin_b", List.of("SYSTEM_ADMIN"), true, false
        );
        assertThrows(ResourceNotFoundException.class, () -> invitationService.revokeInvite(
                adminB, invite.id(), UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));

        // TC-AO-N04: Anti-enumerasi forgot password untuk email tidak terdaftar
        var neutralResp = passwordResetService.requestReset(
                new ForgotPasswordRequest("TENANT_A", "unknown@alpha.test"),
                "127.0.0.1", "JUnit"
        );
        assertEquals(PasswordResetService.NEUTRAL_MESSAGE, neutralResp.message());

        // TC-AO-P05 & TC-AO-N03: Reset password sukses + revoke Redis sessions + tolak pemakaian ulang
        passwordResetService.requestReset(
                new ForgotPasswordRequest("TENANT_A", "payroll.user@alpha.test"),
                "127.0.0.1", "JUnit"
        );
        String resetUrl = rlsService.executeInTenantTransaction(tenantAId, () -> jdbc.queryForObject(
                "SELECT payload ->> 'resetUrl' FROM hrms.notification_outbox WHERE event_type = 'PASSWORD_RESET_LINK' ORDER BY id DESC LIMIT 1",
                String.class
        ));
        String resetToken = resetUrl.substring(resetUrl.indexOf("token=") + 6);

        // Pastikan DB hanya menyimpan SHA-256 hash, bukan raw token
        String dbTokenHash = rlsService.executeInTenantTransaction(tenantAId, () -> jdbc.queryForObject(
                "SELECT token_hash FROM hrms.password_reset_token ORDER BY id DESC LIMIT 1",
                String.class
        ));
        assertNotNull(dbTokenHash);
        assertEquals(TokenCryptoUtil.sha256Hex(resetToken), dbTokenHash);

        assertThrows(IllegalArgumentException.class, () -> passwordResetService.confirmReset(
                new ResetPasswordRequest(resetToken, "AnotherPass3#", "MismatchPass3#"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));

        passwordResetService.confirmReset(
                new ResetPasswordRequest(resetToken, "NewStrongPass2@", "NewStrongPass2@"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        verify(sessionRegistryService).revokeAllUserSessions(tenantAId, onboarded.userId());

        // Pemakaian ulang token reset ditolak
        assertThrows(IllegalArgumentException.class, () -> passwordResetService.confirmReset(
                new ResetPasswordRequest(resetToken, "AnotherPass3#"),
                UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));
    }
}
