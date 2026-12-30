package hris.hrms.audit;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Serializer snapshot audit yang melakukan redaksi secret dan masking PII sensitif
 * sebelum disimpan ke {@code audit_log} atau {@code notification_outbox}.
 */
@Component
public class PiiMaskingSerializer {

    private static final Set<String> SECRET_KEYS = Set.of(
            "password", "passwordhash", "token", "tokenhash", "secret",
            "mfasecret", "mfasecretenc", "apikey", "cookie", "sessionid",
            "privatekey", "encryptionkey", "blindindexkey"
    );

    private static final Set<String> PII_MASK_KEYS = Set.of(
            "nik", "npwp", "bankaccountnumber", "accountnumber",
            "salary", "basesalary", "grosssalary", "netsalary", "takehomepay"
    );

    private final ObjectMapper objectMapper;

    public PiiMaskingSerializer(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    public String serializeMasked(Map<String, ?> snapshot) {
        if (snapshot == null) {
            return null;
        }
        Map<String, Object> sanitized = sanitizeMap(snapshot);
        return objectMapper.writeValueAsString(sanitized);
    }

    public Map<String, Object> sanitizeMap(Map<String, ?> input) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entry : input.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            String normalizedKey = normalizeKey(key);

            if (SECRET_KEYS.contains(normalizedKey)) {
                result.put(key, "[REDACTED]");
            } else if (PII_MASK_KEYS.contains(normalizedKey)) {
                result.put(key, maskValue(value));
            } else if (value instanceof Map<?, ?> nested) {
                result.put(key, sanitizeUntypedMap(nested));
            } else if (value instanceof List<?> list) {
                result.put(key, sanitizeList(list));
            } else {
                result.put(key, value);
            }
        }
        return result;
    }

    private Map<String, Object> sanitizeUntypedMap(Map<?, ?> input) {
        Map<String, Object> stringKeyed = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : input.entrySet()) {
            if (entry.getKey() != null) {
                stringKeyed.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return sanitizeMap(stringKeyed);
    }

    private List<Object> sanitizeList(List<?> list) {
        return list.stream()
                .map(item -> item instanceof Map<?, ?> nested ? sanitizeUntypedMap(nested) : item)
                .toList();
    }

    private static String normalizeKey(String key) {
        return key == null ? "" : key.replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
    }

    private static String maskValue(Object value) {
        if (value == null) {
            return null;
        }
        String str = String.valueOf(value);
        if (str.length() <= 4) {
            return "****";
        }
        return "****" + str.substring(str.length() - 4);
    }
}
