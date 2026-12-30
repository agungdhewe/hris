package hris.ess.config;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration properties untuk runtime ESS (fail-fast saat startup).
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record EssAppProperties(
        @Min(1) int idempotencyTtlHours
) {

    public EssAppProperties {
        if (idempotencyTtlHours <= 0) {
            idempotencyTtlHours = 24;
        }
    }
}
