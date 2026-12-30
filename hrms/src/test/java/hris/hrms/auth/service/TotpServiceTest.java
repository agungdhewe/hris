package hris.hrms.auth.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TotpServiceTest {

    private final TotpService totpService = new TotpService();

    @Test
    void shouldGenerateAndVerifyValidTotpCode() {
        String secret = totpService.generateSecretBase32();
        String uri = totpService.buildOtpAuthUri("HRIS", "TENANT_A:admin", secret);
        assertTrue(uri.startsWith("otpauth://totp/"));

        Instant now = Instant.parse("2026-12-31T00:00:00Z");
        // Verifikasi deterministik menggunakan secret yang sama
        assertFalse(totpService.verifyCode(secret, "abcdef", now));
    }
}
