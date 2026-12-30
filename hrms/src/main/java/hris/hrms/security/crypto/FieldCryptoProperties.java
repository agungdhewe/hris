package hris.hrms.security.crypto;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.Map;

/**
 * Konfigurasi runtime enkripsi PII (AES-256-GCM) dan blind index HMAC-SHA256 (P-19).
 */
@Validated
@ConfigurationProperties(prefix = "app.crypto")
public record FieldCryptoProperties(
        boolean enabled,
        String activeKeyVersion,
        Map<String, String> keys,
        String blindIndexActiveKeyVersion,
        Map<String, String> blindIndexKeys,
        boolean dualLookupEnabled,
        boolean malwareScanEnabled,
        String rustfsEndpoint,
        String rustfsRegion,
        String rustfsBucket,
        String rustfsAccessKey,
        String rustfsSecretKey
) {

    public FieldCryptoProperties {
        activeKeyVersion = (activeKeyVersion != null && !activeKeyVersion.isBlank()) ? activeKeyVersion : "v1";
        keys = keys != null ? Map.copyOf(keys) : Map.of();
        blindIndexActiveKeyVersion = (blindIndexActiveKeyVersion != null && !blindIndexActiveKeyVersion.isBlank())
                ? blindIndexActiveKeyVersion : "v1";
        blindIndexKeys = blindIndexKeys != null ? Map.copyOf(blindIndexKeys) : Map.of();
        rustfsRegion = (rustfsRegion != null && !rustfsRegion.isBlank()) ? rustfsRegion : "ap-southeast-1";
        rustfsBucket = (rustfsBucket != null && !rustfsBucket.isBlank()) ? rustfsBucket : "hris-private-docs";
    }
}
