package hris.hrms.notification;

import hris.hrms.config.HrisAppProperties;
import hris.hrms.tenancy.TenantRlsService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Worker asinkron ber-ShedLock yang memproses {@code notification_outbox} per tenant
 * dengan RLS aktif, exponential backoff, dan batas batch per eksekusi (rate limiting).
 */
@Component
public class NotificationOutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(NotificationOutboxWorker.class);

    private final JdbcTemplate jdbcTemplate;
    private final TenantRlsService tenantRlsService;
    private final NotificationDispatcher dispatcher;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final int batchLimitPerTenant;
    private final int maxRetries;

    public NotificationOutboxWorker(
            JdbcTemplate jdbcTemplate,
            TenantRlsService tenantRlsService,
            NotificationDispatcher dispatcher,
            ObjectMapper objectMapper,
            Clock clock,
            HrisAppProperties properties
    ) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
        HrisAppProperties.OutboxProperties outboxProps = Objects.requireNonNull(properties).notification().outbox();
        this.batchLimitPerTenant = outboxProps.batchLimit();
        this.maxRetries = outboxProps.maxRetries();
    }

    @Scheduled(fixedDelayString = "${app.notification.outbox.poll-interval-ms:30000}")
    @SchedulerLock(name = "notificationOutboxDispatch", lockAtMostFor = "PT5M", lockAtLeastFor = "PT5S")
    public void processOutbox() {
        List<Long> activeTenants = jdbcTemplate.queryForList(
                "SELECT id FROM hrms.tenant WHERE is_active = true ORDER BY id",
                Long.class
        );
        for (Long tenantId : activeTenants) {
            tenantRlsService.executeInTenantTransaction(tenantId, () -> processTenantOutbox(tenantId));
        }
    }

    public void processTenantOutbox(Long tenantId) {
        List<OutboxRow> pendingRows = jdbcTemplate.query(
                """
                SELECT id, event_type, channel, recipient_ref, payload::text AS payload, retry_count, correlation_id
                FROM hrms.notification_outbox
                WHERE status = 'PENDING' AND next_retry_at <= now()
                ORDER BY created_at ASC
                LIMIT ?
                FOR UPDATE SKIP LOCKED
                """,
                (rs, rowNum) -> new OutboxRow(
                        rs.getLong("id"),
                        rs.getString("event_type"),
                        rs.getString("channel"),
                        rs.getString("recipient_ref"),
                        rs.getString("payload"),
                        rs.getInt("retry_count"),
                        rs.getString("correlation_id")
                ),
                batchLimitPerTenant
        );

        for (OutboxRow row : pendingRows) {
            try {
                Map<String, Object> payloadMap = objectMapper.readValue(
                        row.payloadJson(),
                        new TypeReference<Map<String, Object>>() {}
                );
                dispatcher.dispatch(
                        tenantId,
                        row.eventType(),
                        row.channel(),
                        row.recipientRef(),
                        payloadMap,
                        row.correlationId()
                );
                jdbcTemplate.update(
                        "UPDATE hrms.notification_outbox SET status = 'SENT', last_error = NULL WHERE id = ?",
                        row.id()
                );
            } catch (Exception ex) {
                int nextRetry = row.retryCount() + 1;
                boolean exhausted = nextRetry >= maxRetries;
                String nextStatus = exhausted ? "FAILED" : "PENDING";
                Instant nextRetryAt = Instant.now(clock).plusSeconds(computeBackoffSeconds(nextRetry));
                log.warn("Outbox dispatch failed id={} tenant_id={} retry={} status={} correlation_id={}",
                        row.id(), tenantId, nextRetry, nextStatus, row.correlationId());
                jdbcTemplate.update(
                        """
                        UPDATE hrms.notification_outbox
                        SET status = ?, retry_count = ?, next_retry_at = ?, last_error = ?
                        WHERE id = ?
                        """,
                        nextStatus, nextRetry, Timestamp.from(nextRetryAt), truncateError(ex.getMessage()), row.id()
                );
            }
        }
    }

    static long computeBackoffSeconds(int retryCount) {
        long delay = 60L * (1L << Math.min(retryCount - 1, 6));
        return Math.min(delay, 3600L);
    }

    private static String truncateError(String msg) {
        if (msg == null) {
            return "Dispatch failed";
        }
        return msg.length() > 500 ? msg.substring(0, 500) : msg;
    }

    private record OutboxRow(
            long id,
            String eventType,
            String channel,
            String recipientRef,
            String payloadJson,
            int retryCount,
            String correlationId
    ) {
    }
}
