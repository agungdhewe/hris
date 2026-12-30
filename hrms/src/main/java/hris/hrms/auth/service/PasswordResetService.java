package hris.hrms.auth.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.AuthModels.PasswordResetTokenRow;
import hris.hrms.auth.domain.AuthModels.PreloginTokenTenant;
import hris.hrms.auth.domain.AuthModels.TenantInfo;
import hris.hrms.auth.domain.AuthModels.UserAccountRow;
import hris.hrms.auth.dto.AuthDtos.ForgotPasswordRequest;
import hris.hrms.auth.dto.AuthDtos.NeutralMessageResponse;
import hris.hrms.auth.dto.AuthDtos.ResetPasswordRequest;
import hris.hrms.auth.repository.AuthRepository;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.config.HrisAppProperties;
import hris.hrms.notification.NotificationOutboxService;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Layanan lupa password dan reset password (BR-AUTH-06) dengan respons netral anti-enumerasi
 * dan pencabutan seluruh session Redis lintas namespace {@code hrms}/{@code ess}.
 */
@Service
public class PasswordResetService {

    public static final String NEUTRAL_MESSAGE =
            "Jika data cocok, tautan reset telah dikirim ke email terdaftar.";

    private final AuthRepository authRepository;
    private final TenantRlsService tenantRlsService;
    private final IdempotencyService idempotencyService;
    private final NotificationOutboxService outboxService;
    private final AuditLogService auditLogService;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final PasswordEncoder passwordEncoder;
    private final SessionRegistryService sessionRegistryService;
    private final HrisAppProperties properties;
    private final Clock clock;

    public PasswordResetService(
            AuthRepository authRepository,
            TenantRlsService tenantRlsService,
            IdempotencyService idempotencyService,
            NotificationOutboxService outboxService,
            AuditLogService auditLogService,
            PasswordPolicyValidator passwordPolicyValidator,
            PasswordEncoder passwordEncoder,
            SessionRegistryService sessionRegistryService,
            HrisAppProperties properties,
            Clock clock
    ) {
        this.authRepository = Objects.requireNonNull(authRepository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.outboxService = Objects.requireNonNull(outboxService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.passwordPolicyValidator = Objects.requireNonNull(passwordPolicyValidator);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
        this.sessionRegistryService = Objects.requireNonNull(sessionRegistryService);
        this.properties = Objects.requireNonNull(properties);
        this.clock = Objects.requireNonNull(clock);
    }

    public NeutralMessageResponse requestReset(ForgotPasswordRequest request, String ipAddress, String userAgent) {
        TenantInfo tenant = resolveTenantSilently(request.tenantCode());
        if (tenant == null) {
            return new NeutralMessageResponse(NEUTRAL_MESSAGE);
        }

        String identifier = request.identifier().trim().toLowerCase(Locale.ROOT);
        tenantRlsService.executeInTenantTransaction(tenant.id(), () -> {
            UserAccountRow user = authRepository.findUserByUsernameOrEmail(tenant.id(), identifier).orElse(null);
            if (user == null || !"ACTIVE".equals(user.status())) {
                return null;
            }

            Instant now = Instant.now(clock);
            Instant expiresAt = now.plus(Duration.ofMinutes(properties.security().resetExpiryMinutes()));

            authRepository.invalidateActiveResetTokensForUser(tenant.id(), user.id(), now);

            String rawToken = TokenCryptoUtil.generateRawToken();
            String tokenHash = TokenCryptoUtil.sha256Hex(rawToken);
            long tokenId = authRepository.insertPasswordResetToken(
                    tenant.id(), user.id(), tokenHash, expiresAt, ipAddress, now
            );

            String resetUrl = properties.security().publicBaseUrl().replaceAll("/+$", "")
                    + "/reset-password?token=" + rawToken;

            outboxService.enqueue(new NotificationOutboxService.EnqueueCommand(
                    tenant.id(),
                    null,
                    "PASSWORD_RESET_LINK",
                    NotificationOutboxService.Channel.EMAIL,
                    user.email(),
                    Map.of(
                            "resetTokenId", tokenId,
                            "resetUrl", resetUrl,
                            "expiresAt", expiresAt.toString()
                    ),
                    currentCorrelationId()
            ));

            auditLogService.record(new AuditEventRequest(
                    tenant.id(),
                    null,
                    AuditEventRequest.ActorType.USER,
                    user.id(),
                    null,
                    null,
                    "PASSWORD_RESET_REQUESTED",
                    "password_reset_token",
                    String.valueOf(tokenId),
                    null,
                    Map.of("expiresAt", expiresAt.toString()),
                    null,
                    ipAddress,
                    userAgent,
                    currentCorrelationId()
            ));
            return null;
        });

        return new NeutralMessageResponse(NEUTRAL_MESSAGE);
    }

    public void confirmReset(
            ResetPasswordRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        if (request.confirmPassword() != null && !request.confirmPassword().equals(request.newPassword())) {
            throw new IllegalArgumentException("Konfirmasi password harus sama dengan password baru.");
        }
        String tokenHash = TokenCryptoUtil.sha256Hex(request.token().trim());
        PreloginTokenTenant lookup = authRepository.findResetTokenTenantByHash(tokenHash)
                .orElseThrow(() -> new IllegalArgumentException("Token reset tidak valid atau sudah kedaluwarsa."));

        tenantRlsService.executeInTenantTransaction(lookup.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/public/password-reset/confirm",
                    tokenHash,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Instant now = Instant.now(clock);
                        PasswordResetTokenRow tokenRow = authRepository
                                .findPasswordResetTokenByHash(lookup.tenantId(), tokenHash)
                                .orElseThrow(() -> new IllegalArgumentException("Token reset tidak valid."));

                        if (tokenRow.usedAt() != null || !tokenRow.expiresAt().isAfter(now)) {
                            throw new IllegalArgumentException("Token reset sudah dipakai atau kedaluwarsa.");
                        }

                        var roles = authRepository.findActiveRolesByUserId(lookup.tenantId(), tokenRow.userAccountId());
                        passwordPolicyValidator.validateForRoles(request.newPassword(), roles);

                        int marked = authRepository.markResetTokenUsed(lookup.tenantId(), tokenRow.id(), now);
                        if (marked == 0) {
                            throw new IllegalArgumentException("Token reset sudah digunakan.");
                        }

                        String encodedPassword = passwordEncoder.encode(request.newPassword());
                        authRepository.updatePasswordHash(lookup.tenantId(), tokenRow.userAccountId(), encodedPassword, now);

                        sessionRegistryService.revokeAllUserSessions(lookup.tenantId(), tokenRow.userAccountId());

                        auditLogService.record(new AuditEventRequest(
                                lookup.tenantId(),
                                null,
                                AuditEventRequest.ActorType.USER,
                                tokenRow.userAccountId(),
                                null,
                                null,
                                "PASSWORD_RESET",
                                "user_account",
                                String.valueOf(tokenRow.userAccountId()),
                                null,
                                Map.of("sessionsRevoked", true),
                                null,
                                ipAddress,
                                userAgent,
                                currentCorrelationId()
                        ));
                        return new IdempotencyService.IdempotencyResult(200, "{\"reset\":true}", false);
                    }
            );
            return null;
        });
    }

    private TenantInfo resolveTenantSilently(String tenantCode) {
        if (tenantCode == null || tenantCode.isBlank()) {
            return authRepository.findSingleActiveTenant().orElse(null);
        }
        return authRepository.findActiveTenantByCode(tenantCode.trim()).orElse(null);
    }

    private static String currentCorrelationId() {
        String cid = MDC.get(CorrelationIdFilter.MDC_KEY);
        return (cid != null && !cid.isBlank()) ? cid : UUID.randomUUID().toString();
    }
}
