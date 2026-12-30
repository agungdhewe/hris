package hris.hrms.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Implementasi fallback dispatcher notifikasi (logging terstruktur tanpa membocorkan payload sensitif)
 * saat adapter SMTP belum dikonfigurasi/diaktifkan.
 */
public class LoggingNotificationDispatcher implements NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(LoggingNotificationDispatcher.class);

    @Override
    public void dispatch(
            Long tenantId,
            String eventType,
            String channel,
            String recipientRef,
            Map<String, Object> payload,
            String correlationId
    ) {
        log.info("Dispatching outbox notification tenant_id={} event_type={} channel={} correlation_id={}",
                tenantId, eventType, channel, correlationId);
    }
}
