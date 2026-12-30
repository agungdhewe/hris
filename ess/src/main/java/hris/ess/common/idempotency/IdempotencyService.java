package hris.ess.common.idempotency;

import hris.ess.common.exception.ConflictException;
import hris.ess.config.EssAppProperties;
import hris.ess.tenancy.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Layanan Idempotency-Key berbasis tabel {@code ess.ess_idempotency_key} (dilindungi RLS).
 */
@Service
public class IdempotencyService {

    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;
    private final Duration defaultTtl;

    public IdempotencyService(JdbcTemplate jdbcTemplate, Clock clock, EssAppProperties properties) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.clock = Objects.requireNonNull(clock);
        this.defaultTtl = Duration.ofHours(Objects.requireNonNull(properties).idempotencyTtlHours());
    }

    public record IdempotencyResult(int status, String responseBodyJson, boolean replayed) {
    }

    @Transactional
    public IdempotencyResult execute(
            UUID idempotencyKey,
            String endpoint,
            String canonicalPayload,
            Supplier<IdempotencyResult> action
    ) {
        Objects.requireNonNull(idempotencyKey, "idempotencyKey must not be null");
        Objects.requireNonNull(endpoint, "endpoint must not be null");
        Objects.requireNonNull(action, "action must not be null");

        Long tenantId = TenantContext.requireTenantId();
        String payloadHash = sha256Hex(canonicalPayload != null ? canonicalPayload : "");

        List<ExistingRecord> existing = jdbcTemplate.query(
                """
                SELECT payload_hash, response_status, response_body::text AS response_body
                FROM ess.ess_idempotency_key
                WHERE tenant_id = ? AND endpoint = ? AND idempotency_key = ?
                """,
                (rs, rowNum) -> new ExistingRecord(
                        rs.getString("payload_hash"),
                        (Integer) rs.getObject("response_status"),
                        rs.getString("response_body")
                ),
                tenantId, endpoint, idempotencyKey
        );

        if (!existing.isEmpty()) {
            ExistingRecord record = existing.getFirst();
            if (!record.payloadHash().equals(payloadHash)) {
                throw new ConflictException(
                        "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key sudah digunakan dengan payload berbeda."
                );
            }
            if (record.responseStatus() != null) {
                return new IdempotencyResult(record.responseStatus(), record.responseBody(), true);
            }
        } else {
            Instant expiresAt = Instant.now(clock).plus(defaultTtl);
            jdbcTemplate.update(
                    """
                    INSERT INTO ess.ess_idempotency_key (tenant_id, idempotency_key, endpoint, payload_hash, expires_at)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT (tenant_id, endpoint, idempotency_key) DO NOTHING
                    """,
                    tenantId, idempotencyKey, endpoint, payloadHash, Timestamp.from(expiresAt)
            );
        }

        IdempotencyResult result = action.get();
        jdbcTemplate.update(
                """
                UPDATE ess.ess_idempotency_key
                SET response_status = ?, response_body = ?::jsonb
                WHERE tenant_id = ? AND endpoint = ? AND idempotency_key = ?
                """,
                result.status(), result.responseBodyJson(), tenantId, endpoint, idempotencyKey
        );
        return new IdempotencyResult(result.status(), result.responseBodyJson(), false);
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private record ExistingRecord(String payloadHash, Integer responseStatus, String responseBody) {
    }
}
