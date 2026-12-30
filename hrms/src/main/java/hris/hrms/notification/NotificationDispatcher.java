package hris.hrms.notification;

import java.util.Map;

/**
 * Abstraksi pengirim notifikasi outbox (EMAIL / IN_APP).
 */
public interface NotificationDispatcher {

    void dispatch(
            Long tenantId,
            String eventType,
            String channel,
            String recipientRef,
            Map<String, Object> payload,
            String correlationId
    );
}
