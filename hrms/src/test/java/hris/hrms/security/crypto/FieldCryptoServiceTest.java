package hris.hrms.security.crypto;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class FieldCryptoServiceTest {

    private static final String KEY_V1 = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String KEY_V2 = Base64.getEncoder().encodeToString("12345678901234567890123456789012".getBytes());
    private static final String BI_V1 = Base64.getEncoder().encodeToString("blind-key-v1-32-bytes-long-12345".getBytes());
    private static final String BI_V2 = Base64.getEncoder().encodeToString("blind-key-v2-32-bytes-long-67890".getBytes());

    @Test
    void shouldEncryptDecryptAndIsolateBlindIndexAcrossTenants() {
        FieldCryptoProperties props = new FieldCryptoProperties(
                true, "v1", Map.of("v1", KEY_V1),
                "v1", Map.of("v1", BI_V1), false, false,
                "http://localhost:9000", "ap-southeast-1", "hris-private-docs", "", ""
        );
        FieldCryptoService service = new FieldCryptoService(props, mock(JdbcTemplate.class));
        assertDoesNotThrow(service::runStartupSelfTest);

        FieldCryptoService.EncryptedField enc = service.encrypt("3171010101900001");
        assertTrue(enc.value().startsWith("v1:"));
        assertEquals("v1", enc.keyVersion());
        assertEquals("3171010101900001", service.decrypt(enc.value(), enc.keyVersion()));

        // TC-EMP-E01: NIK identik di 2 tenant menghasilkan blind_index berbeda
        String biTenantA = service.computeBlindIndex(1L, "nik", "3171-0101-0190-0001").hash();
        String biTenantB = service.computeBlindIndex(2L, "nik", "3171 0101 0190 0001").hash();
        assertNotNull(biTenantA);
        assertEquals(64, biTenantA.length());
        assertNotEquals(biTenantA, biTenantB);
    }

    @Test
    void shouldSupportKeyRotationAndDualLookup() {
        FieldCryptoProperties v1Props = new FieldCryptoProperties(
                true, "v1", Map.of("v1", KEY_V1),
                "v1", Map.of("v1", BI_V1), false, false,
                "http://localhost:9000", "ap-southeast-1", "hris-private-docs", "", ""
        );
        FieldCryptoService v1Service = new FieldCryptoService(v1Props, mock(JdbcTemplate.class));
        FieldCryptoService.EncryptedField encV1 = v1Service.encrypt("3201010101900002");

        FieldCryptoProperties v2Props = new FieldCryptoProperties(
                true, "v2", Map.of("v1", KEY_V1, "v2", KEY_V2),
                "v2", Map.of("v1", BI_V1, "v2", BI_V2), true, false,
                "http://localhost:9000", "ap-southeast-1", "hris-private-docs", "", ""
        );
        FieldCryptoService v2Service = new FieldCryptoService(v2Props, mock(JdbcTemplate.class));

        // Data v1 tetap bisa didekripsi saat aktif v2
        assertEquals("3201010101900002", v2Service.decrypt(encV1.value(), "v1"));

        // Dual lookup menghasilkan hash v1 dan v2
        List<String> hashes = v2Service.computeLookupBlindIndexes(1L, "nik", "3201010101900002");
        assertEquals(2, hashes.size());
    }
}
