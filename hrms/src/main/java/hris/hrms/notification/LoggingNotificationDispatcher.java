package hris.hrms.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Implementasi default dispatcher notifikasi (logging terstruktur tanpa membocorkan payload sensitif)
 * sampai adapter SMTP / in-app diaktifkan pada modul terkait.
 */
@Component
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
