package hris.hrms.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new DummyController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void shouldReturnStructured409OnConflict() throws Exception {
        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"))
                .andExpect(jsonPath("$.correlation_id").isNotEmpty())
                .andExpect(jsonPath("$.field_errors").isArray());
    }

    @Test
    void shouldReturn429WithRetryAfterHeader() throws Exception {
        mockMvc.perform(get("/test/rate-limit"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "45"))
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
    }

    @Test
    void shouldReturn500WithoutLeakingInternalDetails() throws Exception {
        mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("Terjadi kesalahan pada server. Gunakan correlationId untuk pelacakan."))
                .andExpect(jsonPath("$.correlation_id").isNotEmpty());
    }

    @RestController
    static class DummyController {
        @GetMapping("/test/conflict")
        String conflict() {
            throw new ConflictException("IDEMPOTENCY_CONFLICT", "Payload berbeda");
        }

        @GetMapping("/test/rate-limit")
        String rateLimit() {
            throw new RateLimitExceededException("Terlalu banyak percobaan", 45);
        }

        @GetMapping("/test/boom")
        String boom() {
            throw new RuntimeException("SQL: SELECT * FROM secret_table");
        }
    }
}
