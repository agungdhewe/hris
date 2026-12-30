package hris.hrms.audit;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PiiMaskingSerializerTest {

    private final PiiMaskingSerializer serializer = new PiiMaskingSerializer(new ObjectMapper());

    @Test
    void shouldRedactSecretsAndMaskPiiFields() {
        Map<String, Object> input = Map.of(
                "fullName", "Budi Santoso",
                "password", "SuperSecret123!",
                "token_hash", "abcdef123456",
                "nik", "3201234567890123",
                "bank_account_number", "1234567890",
                "baseSalary", "15000000",
                "nested", Map.of("api_key", "key-xyz", "npwp", "091234567890123")
        );

        String json = serializer.serializeMasked(input);

        assertFalse(json.contains("SuperSecret123!"));
        assertFalse(json.contains("abcdef123456"));
        assertFalse(json.contains("320123456789"));
        assertFalse(json.contains("key-xyz"));
        assertTrue(json.contains("[REDACTED]"));
        assertTrue(json.contains("****0123"));
        assertTrue(json.contains("****7890"));
        assertTrue(json.contains("Budi Santoso"));
    }

    @Test
    void shouldReturnNullWhenSnapshotIsNull() {
        assertEquals(null, serializer.serializeMasked(null));
    }
}
