package hris.contracts.v1;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ApiErrorResponseTest {

    @Test
    void shouldCreateImmutableErrorResponseWithDefaults() {
        ApiErrorResponse error = ApiErrorResponse.of("VALIDATION_ERROR", "Input tidak valid", "corr-123");

        assertEquals("VALIDATION_ERROR", error.code());
        assertEquals("Input tidak valid", error.message());
        assertEquals("corr-123", error.correlation_id());
        assertNotNull(error.timestamp());
        assertEquals(List.of(), error.field_errors());
    }

    @Test
    void shouldRejectNullCodeOrMessage() {
        assertThrows(NullPointerException.class,
                () -> new ApiErrorResponse(null, "msg", "corr", Instant.now(), List.of()));
        assertThrows(NullPointerException.class,
                () -> new ApiErrorResponse("ERR", null, "corr", Instant.now(), List.of()));
    }
}
