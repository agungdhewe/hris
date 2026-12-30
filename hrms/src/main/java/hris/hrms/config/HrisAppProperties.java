package hris.hrms.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration properties untuk runtime HRMS (fail-fast saat startup).
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record HrisAppProperties(
        @Valid NotificationProperties notification
) {

    public HrisAppProperties {
        notification = notification != null ? notification : new NotificationProperties(null);
    }

    public record NotificationProperties(@Valid OutboxProperties outbox) {
        public NotificationProperties {
            outbox = outbox != null ? outbox : new OutboxProperties(50, 30_000L, 5);
        }
    }

    public record OutboxProperties(
            @Min(1) int batchLimit,
            @Min(1000) long pollIntervalMs,
            @Min(1) int maxRetries
    ) {
        public OutboxProperties {
            if (batchLimit <= 0) {
                batchLimit = 50;
            }
            if (pollIntervalMs <= 0) {
                pollIntervalMs = 30_000L;
            }
            if (maxRetries <= 0) {
                maxRetries = 5;
            }
        }
    }
}
