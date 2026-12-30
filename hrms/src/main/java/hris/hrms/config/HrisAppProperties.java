package hris.hrms.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration properties untuk runtime HRMS (fail-fast saat startup).
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record HrisAppProperties(
        @Valid NotificationProperties notification,
        @Valid SecurityProperties security,
        @Valid InfoProperties info
) {

    public HrisAppProperties(NotificationProperties notification, SecurityProperties security) {
        this(notification, security, null);
    }

    @ConstructorBinding
    public HrisAppProperties {
        notification = notification != null ? notification : new NotificationProperties(null);
        security = security != null ? security : new SecurityProperties(null, null, 48, 30, 5, 15, 10, 60, "HRIS", "http://localhost:8080");
        info = info != null ? info : new InfoProperties("HRIS Back-Office", "0.1.0");
    }

    public record InfoProperties(
            @NotBlank String title,
            @NotBlank String version
    ) {
        public InfoProperties {
            if (title == null || title.isBlank()) title = "HRIS Back-Office";
            if (version == null || version.isBlank()) version = "0.1.0";
        }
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

    public record PasswordProperties(
            @Min(8) int minLength,
            @Min(12) int privilegedMinLength
    ) {
        public PasswordProperties {
            if (minLength <= 0) minLength = 8;
            if (privilegedMinLength <= 0) privilegedMinLength = 12;
        }
    }

    public record MfaProperties(Boolean enforce) {
        public MfaProperties {
            enforce = enforce != null ? enforce : Boolean.TRUE;
        }

        public boolean isEnforce() {
            return Boolean.TRUE.equals(enforce);
        }
    }

    public record SecurityProperties(
            @Valid PasswordProperties password,
            @Valid MfaProperties mfa,
            @Min(1) int inviteExpiryHours,
            @Min(5) int resetExpiryMinutes,
            @Min(1) int loginMaxAttempts,
            @Min(1) int loginLockoutMinutes,
            @Min(1) int publicRateLimitMaxRequests,
            @Min(1) int publicRateLimitWindowSeconds,
            @NotBlank String mfaIssuer,
            @NotBlank String publicBaseUrl
    ) {
        public SecurityProperties {
            password = password != null ? password : new PasswordProperties(8, 12);
            mfa = mfa != null ? mfa : new MfaProperties(Boolean.TRUE);
            if (inviteExpiryHours <= 0) inviteExpiryHours = 48;
            if (resetExpiryMinutes <= 0) resetExpiryMinutes = 30;
            if (loginMaxAttempts <= 0) loginMaxAttempts = 5;
            if (loginLockoutMinutes <= 0) loginLockoutMinutes = 15;
            if (publicRateLimitMaxRequests <= 0) publicRateLimitMaxRequests = 10;
            if (publicRateLimitWindowSeconds <= 0) publicRateLimitWindowSeconds = 60;
            if (mfaIssuer == null || mfaIssuer.isBlank()) mfaIssuer = "HRIS";
            if (publicBaseUrl == null || publicBaseUrl.isBlank()) publicBaseUrl = "http://localhost:8080";
        }
    }
}
