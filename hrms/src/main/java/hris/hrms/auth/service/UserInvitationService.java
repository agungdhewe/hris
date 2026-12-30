package hris.hrms.auth.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.AuthConstants;
import hris.hrms.auth.domain.AuthModels.PreloginTokenTenant;
import hris.hrms.auth.domain.AuthModels.UserInvitationRow;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.domain.InvitationStatus;
import hris.hrms.auth.dto.AuthDtos.OnboardingCompleteResponse;
import hris.hrms.auth.dto.AuthDtos.OnboardingTokenValidationResponse;
import hris.hrms.auth.dto.CreateInviteRequest;
import hris.hrms.auth.dto.InviteSummaryResponse;
import hris.hrms.auth.dto.OnboardingCompleteRequest;
import hris.hrms.auth.repository.AuthRepository;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.config.HrisAppProperties;
import hris.hrms.notification.NotificationOutboxService;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Layanan manajemen undangan user ({@code user_invitation}) dan penyelesaian onboarding.
 */
@Service
public class UserInvitationService {

    private static final Set<String> SYSTEM_ADMIN_ONLY_ROLES = Set.of(
            "SYSTEM_ADMIN",
            "PAYROLL_OFFICER",
            "HR_ADMIN",
            "AUDITOR"
    );

    private final AuthRepository authRepository;
    private final TenantRlsService tenantRlsService;
    private final IdempotencyService idempotencyService;
    private final NotificationOutboxService outboxService;
    private final AuditLogService auditLogService;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper objectMapper;
    private final HrisAppProperties properties;
    private final Clock clock;

    public UserInvitationService(
            AuthRepository authRepository,
            TenantRlsService tenantRlsService,
            IdempotencyService idempotencyService,
            NotificationOutboxService outboxService,
            AuditLogService auditLogService,
            PasswordPolicyValidator passwordPolicyValidator,
            PasswordEncoder passwordEncoder,
            ObjectMapper objectMapper,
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
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.properties = Objects.requireNonNull(properties);
        this.clock = Objects.requireNonNull(clock);
    }

    public InviteSummaryResponse createInvite(
            HrisSessionPrincipal actor,
            CreateInviteRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        String roleCode = request.roleCode().trim().toUpperCase(Locale.ROOT);
        String scopeType = request.scopeType().trim().toUpperCase(Locale.ROOT);
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);

        validateInvitePermission(actor, roleCode);
        if (!AuthConstants.ALLOWED_SCOPE_TYPES.contains(scopeType)) {
            throw new IllegalArgumentException("Scope type tidak valid.");
        }

        String canonicalPayload = normalizedEmail + "|" + roleCode + "|" + scopeType + "|" + request.personId();

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/admin/invitations",
                    canonicalPayload,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        if (authRepository.existsUserByEmail(actor.tenantId(), normalizedEmail)
                                || authRepository.existsPendingInvitationByEmail(actor.tenantId(), normalizedEmail)) {
                            throw new ConflictException(
                                    "INVITE_DUPLICATE",
                                    "Email sudah terdaftar atau masih memiliki undangan PENDING."
                            );
                        }

                        String rawToken = TokenCryptoUtil.generateRawToken();
                        String tokenHash = TokenCryptoUtil.sha256Hex(rawToken);
                        Instant now = Instant.now(clock);
                        Instant expiresAt = now.plus(Duration.ofHours(properties.security().inviteExpiryHours()));

                        long invitationId = authRepository.insertInvitation(
                                actor.tenantId(),
                                request.personId(),
                                normalizedEmail,
                                roleCode,
                                scopeType,
                                request.scopeCompanyId(),
                                request.scopeSiteId(),
                                request.scopeUnitId(),
                                tokenHash,
                                expiresAt,
                                actor.userId()
                        );

                        String onboardingUrl = properties.security().publicBaseUrl().replaceAll("/+$", "")
                                + "/onboarding?token=" + rawToken;

                        outboxService.enqueue(new NotificationOutboxService.EnqueueCommand(
                                actor.tenantId(),
                                request.scopeCompanyId(),
                                "USER_INVITATION",
                                NotificationOutboxService.Channel.EMAIL,
                                normalizedEmail,
                                Map.of(
                                        "invitationId", invitationId,
                                        "onboardingUrl", onboardingUrl,
                                        "roleCode", roleCode,
                                        "expiresAt", expiresAt.toString()
                                ),
                                currentCorrelationId()
                        ));

                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(),
                                request.scopeCompanyId(),
                                AuditEventRequest.ActorType.USER,
                                actor.userId(),
                                String.join(",", actor.roles()),
                                null,
                                "USER_INVITED",
                                "user_invitation",
                                String.valueOf(invitationId),
                                null,
                                Map.of(
                                        "email", normalizedEmail,
                                        "roleCode", roleCode,
                                        "scopeType", scopeType,
                                        "personId", request.personId() != null ? request.personId() : "NULL"
                                ),
                                null,
                                ipAddress,
                                userAgent,
                                currentCorrelationId()
                        ));

                        InviteSummaryResponse summary = new InviteSummaryResponse(
                                invitationId,
                                request.personId(),
                                normalizedEmail,
                                roleCode,
                                scopeType,
                                InvitationStatus.PENDING.name(),
                                expiresAt,
                                now,
                                "PENDING"
                        );
                        return new IdempotencyService.IdempotencyResult(
                                201,
                                objectMapper.writeValueAsString(summary),
                                false
                        );
                    }
            );
            return objectMapper.readValue(result.responseBodyJson(), InviteSummaryResponse.class);
        });
    }

    public List<InviteSummaryResponse> listInvitations(HrisSessionPrincipal actor, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = Math.max(page, 0) * safeSize;
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> authRepository.listInvitationsWithOutbox(actor.tenantId(), safeSize, offset)
        );
    }

    public InviteSummaryResponse resendInvite(
            HrisSessionPrincipal actor,
            long invitationId,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/admin/invitations/" + invitationId + "/resend",
                    String.valueOf(invitationId),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        UserInvitationRow inv = authRepository.findInvitationById(actor.tenantId(), invitationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Undangan tidak ditemukan."));
                        if (inv.status() != InvitationStatus.PENDING) {
                            throw new ConflictException("INVITE_NOT_PENDING", "Hanya undangan PENDING yang dapat dikirim ulang.");
                        }

                        String rawToken = TokenCryptoUtil.generateRawToken();
                        String newTokenHash = TokenCryptoUtil.sha256Hex(rawToken);
                        Instant now = Instant.now(clock);
                        Instant newExpiresAt = now.plus(Duration.ofHours(properties.security().inviteExpiryHours()));

                        int updated = authRepository.updateInvitationTokenForResend(
                                actor.tenantId(), invitationId, newTokenHash, newExpiresAt, now
                        );
                        if (updated == 0) {
                            throw new ConflictException("INVITE_NOT_PENDING", "Status undangan berubah.");
                        }

                        String onboardingUrl = properties.security().publicBaseUrl().replaceAll("/+$", "")
                                + "/onboarding?token=" + rawToken;

                        outboxService.enqueue(new NotificationOutboxService.EnqueueCommand(
                                actor.tenantId(),
                                inv.scopeCompanyId(),
                                "USER_INVITATION",
                                NotificationOutboxService.Channel.EMAIL,
                                inv.email(),
                                Map.of(
                                        "invitationId", invitationId,
                                        "onboardingUrl", onboardingUrl,
                                        "roleCode", inv.roleCode(),
                                        "expiresAt", newExpiresAt.toString()
                                ),
                                currentCorrelationId()
                        ));

                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(),
                                inv.scopeCompanyId(),
                                AuditEventRequest.ActorType.USER,
                                actor.userId(),
                                String.join(",", actor.roles()),
                                null,
                                "USER_INVITE_RESENT",
                                "user_invitation",
                                String.valueOf(invitationId),
                                null,
                                Map.of("email", inv.email(), "expiresAt", newExpiresAt.toString()),
                                null,
                                ipAddress,
                                userAgent,
                                currentCorrelationId()
                        ));

                        InviteSummaryResponse summary = new InviteSummaryResponse(
                                inv.id(), inv.personId(), inv.email(), inv.roleCode(), inv.scopeType(),
                                InvitationStatus.PENDING.name(), newExpiresAt, inv.createdAt(), "PENDING"
                        );
                        return new IdempotencyService.IdempotencyResult(
                                200,
                                objectMapper.writeValueAsString(summary),
                                false
                        );
                    }
            );
            return objectMapper.readValue(result.responseBodyJson(), InviteSummaryResponse.class);
        });
    }

    public void revokeInvite(
            HrisSessionPrincipal actor,
            long invitationId,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/admin/invitations/" + invitationId + "/revoke",
                    String.valueOf(invitationId),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        UserInvitationRow inv = authRepository.findInvitationById(actor.tenantId(), invitationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Undangan tidak ditemukan."));
                        if (inv.status() != InvitationStatus.PENDING) {
                            throw new ConflictException("INVITE_NOT_PENDING", "Hanya undangan PENDING yang dapat dicabut.");
                        }
                        int updated = authRepository.revokeInvitation(actor.tenantId(), invitationId, Instant.now(clock));
                        if (updated == 0) {
                            throw new ConflictException("INVITE_NOT_PENDING", "Status undangan berubah.");
                        }
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(),
                                inv.scopeCompanyId(),
                                AuditEventRequest.ActorType.USER,
                                actor.userId(),
                                String.join(",", actor.roles()),
                                null,
                                "USER_INVITE_REVOKED",
                                "user_invitation",
                                String.valueOf(invitationId),
                                Map.of("status", "PENDING"),
                                Map.of("status", "REVOKED"),
                                null,
                                ipAddress,
                                userAgent,
                                currentCorrelationId()
                        ));
                        return new IdempotencyService.IdempotencyResult(200, "{\"revoked\":true}", false);
                    }
            );
            return null;
        });
    }

    public OnboardingTokenValidationResponse validateOnboardingToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return new OnboardingTokenValidationResponse(false, null, null, "Token undangan tidak valid.");
        }
        String tokenHash = TokenCryptoUtil.sha256Hex(rawToken.trim());
        PreloginTokenTenant lookup = authRepository.findInvitationTenantByTokenHash(tokenHash).orElse(null);
        if (lookup == null) {
            return new OnboardingTokenValidationResponse(false, null, null, "Token undangan tidak valid atau kedaluwarsa.");
        }

        return tenantRlsService.executeInTenantTransaction(lookup.tenantId(), () -> {
            UserInvitationRow inv = authRepository.findInvitationByTokenHash(lookup.tenantId(), tokenHash)
                    .orElse(null);
            if (inv == null || inv.status() != InvitationStatus.PENDING
                    || !inv.expiresAt().isAfter(Instant.now(clock))) {
                return new OnboardingTokenValidationResponse(false, null, null, "Token undangan sudah tidak berlaku.");
            }
            return new OnboardingTokenValidationResponse(true, inv.email(), inv.roleCode(), "Token valid.");
        });
    }

    public OnboardingCompleteResponse completeOnboarding(
            OnboardingCompleteRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        String tokenHash = TokenCryptoUtil.sha256Hex(request.token().trim());
        PreloginTokenTenant lookup = authRepository.findInvitationTenantByTokenHash(tokenHash)
                .orElseThrow(() -> new IllegalArgumentException("Token undangan tidak valid atau kedaluwarsa."));

        String normalizedUsername = request.username().trim();
        String canonicalPayload = tokenHash + "|" + normalizedUsername.toLowerCase(Locale.ROOT);

        return tenantRlsService.executeInTenantTransaction(lookup.tenantId(), () -> {
            IdempotencyService.IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/public/onboarding/complete",
                    canonicalPayload,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Instant now = Instant.now(clock);
                        UserInvitationRow inv = authRepository.findInvitationByTokenHash(lookup.tenantId(), tokenHash)
                                .orElseThrow(() -> new IllegalArgumentException("Token undangan tidak valid."));
                        if (inv.status() != InvitationStatus.PENDING || !inv.expiresAt().isAfter(now)) {
                            throw new IllegalArgumentException("Token undangan sudah kedaluwarsa atau tidak berlaku.");
                        }
                        passwordPolicyValidator.validateForRoles(request.password(), List.of(inv.roleCode()));
                        if (authRepository.existsUserByUsername(lookup.tenantId(), normalizedUsername)) {
                            throw new ConflictException("USERNAME_EXISTS", "Username sudah digunakan.");
                        }

                        String encodedPassword = passwordEncoder.encode(request.password());
                        long userId = authRepository.insertUserAccount(
                                lookup.tenantId(),
                                inv.personId(),
                                normalizedUsername,
                                inv.email(),
                                encodedPassword,
                                now
                        );

                        authRepository.insertRoleAssignment(
                                lookup.tenantId(),
                                userId,
                                inv.roleCode(),
                                inv.scopeType(),
                                inv.scopeCompanyId(),
                                inv.scopeSiteId(),
                                inv.scopeUnitId(),
                                inv.invitedBy(),
                                now
                        );

                        int accepted = authRepository.markInvitationAccepted(lookup.tenantId(), inv.id(), userId, now);
                        if (accepted == 0) {
                            throw new ConflictException("INVITE_ALREADY_USED", "Undangan sudah diproses.");
                        }

                        auditLogService.record(new AuditEventRequest(
                                lookup.tenantId(),
                                inv.scopeCompanyId(),
                                AuditEventRequest.ActorType.USER,
                                userId,
                                inv.roleCode(),
                                null,
                                "USER_ONBOARDED",
                                "user_account",
                                String.valueOf(userId),
                                null,
                                Map.of("username", normalizedUsername, "roleCode", inv.roleCode()),
                                null,
                                ipAddress,
                                userAgent,
                                currentCorrelationId()
                        ));

                        boolean mfaRequired = AuthConstants.requiresMfa(List.of(inv.roleCode()));
                        String redirectUrl = mfaRequired ? "/login?onboarded=mfa_required" : "/login?onboarded=success";
                        OnboardingCompleteResponse resp = new OnboardingCompleteResponse(
                                userId,
                                normalizedUsername,
                                mfaRequired,
                                redirectUrl
                        );
                        return new IdempotencyService.IdempotencyResult(
                                201,
                                objectMapper.writeValueAsString(resp),
                                false
                        );
                    }
            );
            return objectMapper.readValue(result.responseBodyJson(), OnboardingCompleteResponse.class);
        });
    }

    private static void validateInvitePermission(HrisSessionPrincipal actor, String targetRoleCode) {
        if (actor.roles().contains("SYSTEM_ADMIN")) {
            return;
        }
        if (actor.roles().contains("HR_ADMIN") && !SYSTEM_ADMIN_ONLY_ROLES.contains(targetRoleCode)) {
            return;
        }
        throw new AccessDeniedException("Anda tidak memiliki izin mengundang role " + targetRoleCode);
    }

    private static String currentCorrelationId() {
        String cid = MDC.get(CorrelationIdFilter.MDC_KEY);
        return (cid != null && !cid.isBlank()) ? cid : UUID.randomUUID().toString();
    }
}
