package hris.contracts.v1;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Standar payload error API seragam lintas modul HRIS (v1).
 * Tanpa stack trace atau detail internal sensitif.
 */
public record ApiErrorResponse(
        String code,
        String message,
        String correlation_id,
        Instant timestamp,
        List<FieldError> field_errors
) {

    public ApiErrorResponse {
        Objects.requireNonNull(code, "code must not be null");
        Objects.requireNonNull(message, "message must not be null");
        timestamp = timestamp != null ? timestamp : Instant.now();
        field_errors = field_errors != null ? List.copyOf(field_errors) : List.of();
    }

    public static ApiErrorResponse of(String code, String message, String correlationId) {
        return new ApiErrorResponse(code, message, correlationId, Instant.now(), List.of());
    }

    public record FieldError(String field, String message) {
        public FieldError {
            Objects.requireNonNull(field, "field must not be null");
            Objects.requireNonNull(message, "message must not be null");
        }
    }
}
