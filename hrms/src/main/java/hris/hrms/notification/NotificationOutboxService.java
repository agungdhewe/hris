package hris.hrms.notification;

import hris.hrms.audit.PiiMaskingSerializer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;

/**
 * Layanan transactional outbox untuk menyimpan event notifikasi ke {@code hrms.notification_outbox}
 * dalam transaksi bisnis yang sama (tanpa memanggil SMTP sinkron di dalam {@code @Transactional}).
 */
@Service
public class NotificationOutboxService {

    private final JdbcTemplate jdbcTemplate;
    private final PiiMaskingSerializer maskingSerializer;

    public NotificationOutboxService(JdbcTemplate jdbcTemplate, PiiMaskingSerializer maskingSerializer) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.maskingSerializer = Objects.requireNonNull(maskingSerializer);
    }

    public record EnqueueCommand(
            Long tenantId,
            Long companyId,
            String eventType,
            Channel channel,
            String recipientRef,
            Map<String, ?> payload,
            String correlationId
    ) {
        public EnqueueCommand {
            Objects.requireNonNull(tenantId, "tenantId must not be null");
            Objects.requireNonNull(eventType, "eventType must not be null");
            Objects.requireNonNull(channel, "channel must not be null");
            Objects.requireNonNull(recipientRef, "recipientRef must not be null");
            Objects.requireNonNull(correlationId, "correlationId must not be null");
        }
    }

    public enum Channel {
        IN_APP,
        EMAIL
    }

    public void enqueue(EnqueueCommand cmd) {
        Objects.requireNonNull(cmd, "cmd must not be null");
        String safePayload = maskingSerializer.serializeMasked(cmd.payload() != null ? cmd.payload() : Map.of());

        jdbcTemplate.update(
                """
                INSERT INTO hrms.notification_outbox (
                    tenant_id, company_id, event_type, channel, recipient_ref,
                    payload, status, retry_count, next_retry_at, correlation_id
                ) VALUES (?, ?, ?, ?, ?, ?::jsonb, 'PENDING', 0, now(), ?)
                """,
                cmd.tenantId(),
                cmd.companyId(),
                cmd.eventType(),
                cmd.channel().name(),
                cmd.recipientRef(),
                safePayload,
                cmd.correlationId()
        );
    }
}
