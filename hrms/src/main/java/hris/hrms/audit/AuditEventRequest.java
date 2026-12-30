package hris.hrms.audit;

import java.util.Map;
import java.util.Objects;

/**
 * Payload terstruktur untuk pencatatan event ke {@code hrms.audit_log}.
 */
public record AuditEventRequest(
        Long tenantId,
        Long companyId,
        ActorType actorType,
        Long actorId,
        String actorRole,
        Long impersonatorOrDelegateId,
        String action,
        String entityType,
        String entityId,
        Map<String, ?> beforeSnapshot,
        Map<String, ?> afterSnapshot,
        String reason,
        String ipAddress,
        String userAgent,
        String correlationId
) {

    public AuditEventRequest {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        actorType = actorType != null ? actorType : ActorType.USER;
        Objects.requireNonNull(action, "action must not be null");
        Objects.requireNonNull(entityType, "entityType must not be null");
        Objects.requireNonNull(correlationId, "correlationId must not be null");
    }

    public enum ActorType {
        USER,
        API_CLIENT,
        SYSTEM_JOB
    }
}
