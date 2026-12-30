package hris.hrms.auth.domain;

import java.time.Instant;

public record AuthModels() {

    public record TenantInfo(long id, String tenantCode, String name, boolean active) {}

    public record UserAccountRow(
            long id,
            long tenantId,
            Long personId,
            String username,
            String email,
            String passwordHash,
            boolean mfaEnabled,
            String mfaSecretEnc,
            String status
    ) {}

    public record RoleAssignmentRow(
            long id,
            String roleCode,
            String scopeType,
            Long scopeCompanyId,
            Long scopeSiteId,
            Long scopeUnitId
    ) {}

    public record UserInvitationRow(
            long id,
            long tenantId,
            Long personId,
            String email,
            String roleCode,
            String scopeType,
            Long scopeCompanyId,
            Long scopeSiteId,
            Long scopeUnitId,
            String tokenHash,
            InvitationStatus status,
            Instant expiresAt,
            long invitedBy,
            Long acceptedUserId,
            Instant acceptedAt,
            Instant createdAt
    ) {}

    public record PasswordResetTokenRow(
            long id,
            long tenantId,
            long userAccountId,
            String tokenHash,
            Instant expiresAt,
            Instant usedAt
    ) {}

    public record PreloginTokenTenant(long recordId, long tenantId, String tenantCode) {}
}
