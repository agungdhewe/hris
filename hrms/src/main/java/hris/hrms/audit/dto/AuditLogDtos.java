package hris.hrms.audit.dto;

import java.time.Instant;

public record AuditLogDtos() {

    public record AuditLogFilter(
            Instant from,
            Instant to,
            String actorType,
            Long actorId,
            String action,
            String entityType,
            String entityId,
            Long companyId,
            String correlationId,
            String sortBy,
            String sortDir,
            int page,
            int size
    ) {}

    public record AuditLogSummaryItem(
            long eventId,
            Long companyId,
            Instant occurredAt,
            String actorType,
            Long actorId,
            String actorRole,
            Long impersonatorOrDelegateId,
            String action,
            String entityType,
            String entityId,
            String reason,
            String correlationId
    ) {}

    public record AuditLogDetailResponse(
            long eventId,
            Long companyId,
            Instant occurredAt,
            String actorType,
            Long actorId,
            String actorRole,
            Long impersonatorOrDelegateId,
            String action,
            String entityType,
            String entityId,
            String beforeSnapshotJson,
            String afterSnapshotJson,
            String reason,
            String ipAddress,
            String userAgent,
            String correlationId
    ) {}
}
