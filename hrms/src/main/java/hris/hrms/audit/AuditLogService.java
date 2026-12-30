package hris.hrms.audit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * Layanan pencatatan {@code audit_log} bersifat append-only (hanya {@code INSERT}).
 * Seluruh snapshot melewati {@link PiiMaskingSerializer} sebelum ditulis.
 */
@Service
public class AuditLogService {

    private final JdbcTemplate jdbcTemplate;
    private final PiiMaskingSerializer maskingSerializer;

    public AuditLogService(JdbcTemplate jdbcTemplate, PiiMaskingSerializer maskingSerializer) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.maskingSerializer = Objects.requireNonNull(maskingSerializer);
    }

    public void record(AuditEventRequest event) {
        Objects.requireNonNull(event, "event must not be null");

        String beforeJson = maskingSerializer.serializeMasked(event.beforeSnapshot());
        String afterJson = maskingSerializer.serializeMasked(event.afterSnapshot());

        jdbcTemplate.update(
                """
                INSERT INTO hrms.audit_log (
                    tenant_id, company_id, actor_type, actor_id, actor_role,
                    impersonator_or_delegate_id, action, entity_type, entity_id,
                    before_snapshot, after_snapshot, reason,
                    ip_address, user_agent, correlation_id
                ) VALUES (
                    ?, ?, ?, ?, ?,
                    ?, ?, ?, ?,
                    ?::jsonb, ?::jsonb, ?,
                    ?::inet, ?, ?
                )
                """,
                event.tenantId(),
                event.companyId(),
                event.actorType().name(),
                event.actorId(),
                event.actorRole(),
                event.impersonatorOrDelegateId(),
                event.action(),
                event.entityType(),
                event.entityId(),
                beforeJson,
                afterJson,
                event.reason(),
                event.ipAddress(),
                event.userAgent(),
                event.correlationId()
        );
    }
}
