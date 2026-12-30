package hris.hrms.auth.dto;

import java.time.Instant;

public record InviteSummaryResponse(
        long id,
        Long personId,
        String email,
        String roleCode,
        String scopeType,
        String status,
        Instant expiresAt,
        Instant createdAt,
        String outboxStatus
) {
}
