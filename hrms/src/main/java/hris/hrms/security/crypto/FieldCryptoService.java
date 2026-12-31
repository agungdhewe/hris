package hris.hrms.security.crypto;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Layanan enkripsi kolom PII (AES-256-GCM + key_version) dan blind index HMAC-SHA256
 * dengan dukungan dual-lookup rotasi kunci & pg_advisory_xact_lock berbasis tenant_id (P-19, C-03, L-03).
 */
@Service
public class FieldCryptoService {

    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final FieldCryptoProperties properties;
    private final JdbcTemplate jdbcTemplate;

    public FieldCryptoService(FieldCryptoProperties properties, JdbcTemplate jdbcTemplate) {
        this.properties = Objects.requireNonNull(properties);
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public record EncryptedField(String value, String keyVersion) {}

    public record BlindIndexResult(String hash, String keyVersion) {}

    public boolean isEncryptionEnabled() {
        return properties.enabled();
    }

    public EncryptedField encrypt(String plaintext) {
        if (plaintext == null) {
            return new EncryptedField(null, null);
        }
        if (!properties.enabled()) {
            return new EncryptedField(plaintext, null);
        }
        String version = normalizeVersion(properties.activeKeyVersion());
        byte[] key = decodeKey(properties.keys(), version, "FIELD_ENCRYPTION_KEY");
        return new EncryptedField(encryptWithKey(plaintext, version, key), version);
    }

    /**
     * Mendekripsi nilai kolom PII terenkripsi menggunakan kunci sesuai {@code keyVersion} yang tersimpan.
     *
     * @param storedValue ciphertext Base64 (IV + GCM tag + ciphertext) atau plaintext bila enkripsi nonaktif
     * @param keyVersion  versi kunci yang digunakan saat enkripsi
     * @return plaintext PII asli
     */
    public String decrypt(String storedValue, String keyVersion) {
        if (storedValue == null || keyVersion == null || keyVersion.isBlank()) {
            return storedValue;
        }
        String version = normalizeVersion(keyVersion);
        byte[] key = decodeKey(properties.keys(), version, "FIELD_ENCRYPTION_KEY");
        return decryptWithKey(storedValue, key);
    }

    /**
     * Menghitung blind index deterministik HMAC-SHA256 terisolasi per tenant ({@code tenantId:fieldName:normalizedValue})
     * agar duplikasi NIK/NPWP/rekening hanya terdeteksi di dalam tenant yang sama tanpa membuka plaintext.
     *
     * @param tenantId  ID tenant pemilik data
     * @param fieldName nama field PII (mis. {@code nik}, {@code npwp}, {@code account_number})
     * @param rawValue  nilai mentah sebelum normalisasi
     * @return pasangan hash heksadesimal dan versi kunci blind index aktif
     */
    public BlindIndexResult computeBlindIndex(long tenantId, String fieldName, String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return new BlindIndexResult(null, null);
        }
        String version = normalizeVersion(properties.blindIndexActiveKeyVersion());
        String keyB64 = properties.blindIndexKeys().get(version);
        if (keyB64 == null || keyB64.isBlank()) {
            if (!properties.enabled()) {
                return new BlindIndexResult(null, null);
            }
            throw new IllegalStateException("Blind index key tidak ditemukan untuk versi: " + version);
        }
        byte[] key = Base64.getDecoder().decode(keyB64.trim());
        String normalized = normalizePii(rawValue);
        String payload = tenantId + ":" + fieldName.toLowerCase(Locale.ROOT) + ":" + normalized;
        return new BlindIndexResult(hmacSha256Hex(key, payload), version);
    }

    /**
     * Menghasilkan daftar hash blind index untuk pencarian duplikat:
     * hanya versi aktif bila dualLookupEnabled=false, atau semua versi kunci terkonfigurasi bila true.
     */
    public List<String> computeLookupBlindIndexes(long tenantId, String fieldName, String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return List.of();
        }
        String normalized = normalizePii(rawValue);
        String payload = tenantId + ":" + fieldName.toLowerCase(Locale.ROOT) + ":" + normalized;

        if (!properties.dualLookupEnabled()) {
            BlindIndexResult active = computeBlindIndex(tenantId, fieldName, rawValue);
            return active.hash() != null ? List.of(active.hash()) : List.of();
        }

        List<String> hashes = new ArrayList<>();
        for (Map.Entry<String, String> entry : properties.blindIndexKeys().entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isBlank()) {
                byte[] key = Base64.getDecoder().decode(entry.getValue().trim());
                hashes.add(hmacSha256Hex(key, payload));
            }
        }
        return List.copyOf(hashes);
    }

    /**
     * Serialisasi transaksi cek duplikat / penulisan blind index per tenant menggunakan
     * {@code pg_advisory_xact_lock} saat masa transisi rotasi kunci (C-03, F-HIGH-05).
     */
    public void acquireTenantBlindIndexLock(long tenantId, String fieldName) {
        long lockKey = (tenantId * 31L) + fieldName.hashCode();
        jdbcTemplate.queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class, lockKey);
    }

    /**
     * Crypto self-test in-memory saat startup tanpa menulis record dummy ke DB produksi (L-03).
     */
    @EventListener(ApplicationReadyEvent.class)
    public void runStartupSelfTest() {
        if (!properties.enabled()) {
            return;
        }
        String sample = "3171010101900001";
        EncryptedField enc = encrypt(sample);
        String dec = decrypt(enc.value(), enc.keyVersion());
        if (!sample.equals(dec)) {
            throw new IllegalStateException("FieldCryptoService startup self-test gagal (decrypt mismatch).");
        }
        BlindIndexResult bi = computeBlindIndex(1L, "nik", sample);
        if (bi.hash() == null || bi.hash().length() != 64) {
            throw new IllegalStateException("FieldCryptoService startup self-test gagal (blind index invalid).");
        }
    }

    public static String normalizePii(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("[\\s.-]+", "").toUpperCase(Locale.ROOT);
    }

    public static String maskPii(String plaintext) {
        if (plaintext == null || plaintext.isBlank()) {
            return "-";
        }
        String trimmed = plaintext.trim();
        if (trimmed.length() <= 4) {
            return "****";
        }
        int visiblePrefix = trimmed.length() >= 12 ? 4 : 0;
        String prefix = visiblePrefix > 0 ? trimmed.substring(0, visiblePrefix) : "";
        String suffix = trimmed.substring(trimmed.length() - 4);
        return prefix + "*".repeat(Math.max(4, trimmed.length() - visiblePrefix - 4)) + suffix;
    }

    private static String encryptWithKey(String plaintext, String version, byte[] keyBytes) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherBytes = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return version + ":" + Base64.getEncoder().encodeToString(iv) + ":"
                    + Base64.getEncoder().encodeToString(cipherBytes);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Gagal mengenkripsi field PII", ex);
        }
    }

    private static String decryptWithKey(String storedValue, byte[] keyBytes) {
        String[] parts = storedValue.split(":", 3);
        if (parts.length != 3) {
            throw new IllegalStateException("Format ciphertext PII tidak valid.");
        }
        try {
            byte[] iv = Base64.getDecoder().decode(parts[1]);
            byte[] cipherBytes = Base64.getDecoder().decode(parts[2]);
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Gagal mendekripsi field PII", ex);
        }
    }

    private static String hmacSha256Hex(byte[] keyBytes, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(keyBytes, "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Gagal menghitung blind index HMAC-SHA256", ex);
        }
    }

    private static byte[] decodeKey(Map<String, String> keys, String version, String envName) {
        String b64 = keys.get(version);
        if (b64 == null || b64.isBlank()) {
            throw new IllegalStateException(envName + " untuk versi " + version + " tidak tersedia.");
        }
        byte[] decoded = Base64.getDecoder().decode(b64.trim());
        if (decoded.length != 32) {
            throw new IllegalStateException(envName + " harus tepat 32 byte (AES-256).");
        }
        return decoded;
    }

    private static String normalizeVersion(String rawVersion) {
        String v = rawVersion.trim().toLowerCase(Locale.ROOT);
        return v.startsWith("v") ? v : "v" + v;
    }
}
