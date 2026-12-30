package hris.hrms.auth.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.AuthConstants;
import hris.hrms.auth.domain.AuthModels.TenantInfo;
import hris.hrms.auth.domain.AuthModels.UserAccountRow;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.dto.AuthDtos.MfaEnrollInitResponse;
import hris.hrms.auth.repository.AuthRepository;
import hris.hrms.common.exception.RateLimitExceededException;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.config.HrisAppProperties;
import hris.hrms.security.crypto.FieldCryptoService;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Layanan autentikasi stateful Redis session, pre-login tenant lookup, dan MFA TOTP.
 */
@Service
public class AuthService {

    private final AuthRepository authRepository;
    private final TenantRlsService tenantRlsService;
    private final PasswordEncoder passwordEncoder;
    private final TotpService totpService;
    private final RedisRateLimiterService rateLimiter;
    private final AuditLogService auditLogService;
    private final FieldCryptoService fieldCryptoService;
    private final HrisAppProperties properties;
    private final Clock clock;

    public AuthService(
            AuthRepository authRepository,
            TenantRlsService tenantRlsService,
            PasswordEncoder passwordEncoder,
            TotpService totpService,
            RedisRateLimiterService rateLimiter,
            AuditLogService auditLogService,
            FieldCryptoService fieldCryptoService,
            HrisAppProperties properties,
            Clock clock
    ) {
        this.authRepository = Objects.requireNonNull(authRepository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
        this.totpService = Objects.requireNonNull(totpService);
        this.rateLimiter = Objects.requireNonNull(rateLimiter);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.fieldCryptoService = Objects.requireNonNull(fieldCryptoService);
        this.properties = Objects.requireNonNull(properties);
        this.clock = Objects.requireNonNull(clock);
    }

    public boolean isSingleTenantMode() {
        return authRepository.countActiveTenants() <= 1;
    }

    public TenantInfo resolveTenant(String tenantCode) {
        if (tenantCode == null || tenantCode.isBlank()) {
            return authRepository.findSingleActiveTenant()
                    .orElseThrow(() -> new BadCredentialsException("Kode perusahaan/tenant wajib diisi."));
        }
        return authRepository.findActiveTenantByCode(tenantCode.trim())
                .orElseThrow(() -> new BadCredentialsException("Kredensial atau kode tenant tidak valid."));
    }

    public HrisSessionPrincipal authenticate(
            String tenantCode,
            String identifier,
            String rawPassword,
            String ipAddress,
            String userAgent
    ) {
        if (identifier == null || identifier.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            throw new BadCredentialsException("Username dan password wajib diisi.");
        }

        TenantInfo tenant = resolveTenant(tenantCode);
        String normalizedIdentifier = identifier.trim().toLowerCase(Locale.ROOT);
        String loginKey = tenant.id() + ":" + normalizedIdentifier;

        if (rateLimiter.isLoginLocked(loginKey)) {
            throw new RateLimitExceededException(
                    "Akun terkunci sementara karena terlalu banyak percobaan gagal.",
                    Duration.ofMinutes(properties.security().loginLockoutMinutes()).toSeconds()
            );
        }

        int maxAttempts = properties.security().loginMaxAttempts();
        Duration lockoutDuration = Duration.ofMinutes(properties.security().loginLockoutMinutes());

        return tenantRlsService.executeInTenantTransaction(tenant.id(), () -> {
            UserAccountRow user = authRepository.findUserByUsernameOrEmail(tenant.id(), normalizedIdentifier)
                    .orElse(null);

            if (user == null || !"ACTIVE".equals(user.status())
                    || !passwordEncoder.matches(rawPassword, user.passwordHash())) {
                rateLimiter.recordLoginFailure(loginKey, maxAttempts, lockoutDuration);
                auditLogService.record(new AuditEventRequest(
                        tenant.id(), null, AuditEventRequest.ActorType.USER,
                        user != null ? user.id() : null, null, null,
                        "LOGIN_FAILED", "user_account",
                        user != null ? String.valueOf(user.id()) : null,
                        null, Map.of("identifier", normalizedIdentifier),
                        null, ipAddress, userAgent, currentCorrelationId()
                ));
                throw new BadCredentialsException("Username atau password tidak valid.");
            }

            rateLimiter.clearLoginFailures(loginKey);
            List<String> roles = authRepository.findActiveRolesByUserId(tenant.id(), user.id());
            boolean mfaRequired = properties.security().mfa().isEnforce() && AuthConstants.requiresMfa(roles);
            boolean mfaEnrollmentRequired = mfaRequired && !user.mfaEnabled();
            boolean mfaVerified = !mfaRequired;

            if (mfaVerified) {
                Instant now = Instant.now(clock);
                authRepository.updateLastLogin(tenant.id(), user.id(), now);
                auditLogService.record(new AuditEventRequest(
                        tenant.id(), null, AuditEventRequest.ActorType.USER,
                        user.id(), String.join(",", roles), null,
                        "LOGIN_SUCCESS", "user_account", String.valueOf(user.id()),
                        null, Map.of("username", user.username()),
                        null, ipAddress, userAgent, currentCorrelationId()
                ));
            }

            return new HrisSessionPrincipal(
                    user.id(),
                    tenant.id(),
                    tenant.tenantCode(),
                    user.username(),
                    roles,
                    mfaVerified,
                    mfaEnrollmentRequired
            );
        });
    }

    public MfaEnrollInitResponse initMfaEnrollment(HrisSessionPrincipal principal) {
        String secret = totpService.generateSecretBase32();
        String uri = totpService.buildOtpAuthUri(
                properties.security().mfaIssuer(),
                principal.tenantCode() + ":" + principal.username(),
                secret
        );
        String qrDataUri = totpService.generateQrPngDataUri(uri, 220);
        return new MfaEnrollInitResponse(secret, uri, qrDataUri);
    }

    public HrisSessionPrincipal confirmMfaEnrollment(
            HrisSessionPrincipal principal,
            String pendingSecret,
            String code,
            String ipAddress,
            String userAgent
    ) {
        if (pendingSecret == null || pendingSecret.isBlank()) {
            throw new IllegalArgumentException("Sesi setup MFA tidak ditemukan. Muat ulang halaman.");
        }
        Instant now = Instant.now(clock);
        if (!totpService.verifyCode(pendingSecret, code, now)) {
            throw new IllegalArgumentException("Kode OTP tidak valid.");
        }

        tenantRlsService.executeInTenantTransaction(principal.tenantId(), () -> {
            FieldCryptoService.EncryptedField encrypted = fieldCryptoService.encrypt(pendingSecret);
            String storedSecret = encrypted.keyVersion() != null
                    ? encrypted.value()
                    : pendingSecret;
            authRepository.enableMfa(principal.tenantId(), principal.userId(), storedSecret, now);
            authRepository.updateLastLogin(principal.tenantId(), principal.userId(), now);
            auditLogService.record(new AuditEventRequest(
                    principal.tenantId(), null, AuditEventRequest.ActorType.USER,
                    principal.userId(), String.join(",", principal.roles()), null,
                    "MFA_ENROLLED", "user_account", String.valueOf(principal.userId()),
                    null, Map.of("mfaEnabled", true),
                    null, ipAddress, userAgent, currentCorrelationId()
            ));
            auditLogService.record(new AuditEventRequest(
                    principal.tenantId(), null, AuditEventRequest.ActorType.USER,
                    principal.userId(), String.join(",", principal.roles()), null,
                    "LOGIN_SUCCESS", "user_account", String.valueOf(principal.userId()),
                    null, Map.of("mfaVerified", true),
                    null, ipAddress, userAgent, currentCorrelationId()
            ));
            return null;
        });

        return principal.withMfaCompleted();
    }

    public HrisSessionPrincipal verifyMfaCode(
            HrisSessionPrincipal principal,
            String code,
            String ipAddress,
            String userAgent
    ) {
        Instant now = Instant.now(clock);
        return tenantRlsService.executeInTenantTransaction(principal.tenantId(), () -> {
            UserAccountRow user = authRepository.findUserById(principal.tenantId(), principal.userId())
                    .orElseThrow(() -> new BadCredentialsException("Akun tidak ditemukan."));
            String decryptedSecret = decryptMfaSecret(user.mfaSecretEnc());
            if (!user.mfaEnabled() || decryptedSecret == null
                    || !totpService.verifyCode(decryptedSecret, code, now)) {
                auditLogService.record(new AuditEventRequest(
                        principal.tenantId(), null, AuditEventRequest.ActorType.USER,
                        principal.userId(), String.join(",", principal.roles()), null,
                        "LOGIN_FAILED", "user_account", String.valueOf(principal.userId()),
                        null, Map.of("reason", "INVALID_MFA_OTP"),
                        null, ipAddress, userAgent, currentCorrelationId()
                ));
                throw new IllegalArgumentException("Kode OTP tidak valid.");
            }

            authRepository.updateLastLogin(principal.tenantId(), principal.userId(), now);
            auditLogService.record(new AuditEventRequest(
                    principal.tenantId(), null, AuditEventRequest.ActorType.USER,
                    principal.userId(), String.join(",", principal.roles()), null,
                    "LOGIN_SUCCESS", "user_account", String.valueOf(principal.userId()),
                    null, Map.of("mfaVerified", true),
                    null, ipAddress, userAgent, currentCorrelationId()
            ));
            return principal.withMfaCompleted();
        });
    }

    private String decryptMfaSecret(String storedSecret) {
        if (storedSecret == null) {
            return null;
        }
        String[] parts = storedSecret.split(":", 3);
        if (parts.length == 3 && parts[0].startsWith("v")) {
            return fieldCryptoService.decrypt(storedSecret, parts[0]);
        }
        return storedSecret;
    }

    private static String currentCorrelationId() {
        String cid = MDC.get(CorrelationIdFilter.MDC_KEY);
        return (cid != null && !cid.isBlank()) ? cid : UUID.randomUUID().toString();
    }
}
