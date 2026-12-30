package hris.hrms.attendance.service;

import hris.hrms.attendance.domain.AttendanceModels.QrKioskDeviceRow;
import hris.hrms.attendance.dto.AttendanceDtos.PunchRequest;
import hris.hrms.attendance.repository.AttendanceRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Validator Scan QR Kiosk dinamis dengan token HMAC berotasi (10-30 detik, toleransi ±1 slot).
 * Menolak QR statis / foto lama maupun perangkat {@code REVOKED} (TC-ATT-N02).
 */
@Component
public class QrAttendanceValidator implements AttendanceValidationStrategy {

    private final AttendanceRepository repository;

    public QrAttendanceValidator(AttendanceRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    @Override
    public String methodCode() {
        return "QR";
    }

    @Override
    public ValidationResult validate(long tenantId, PunchRequest request, Instant now) {
        if (request.qrToken() == null || request.qrToken().isBlank()) {
            throw new IllegalArgumentException("QR token wajib diisi.");
        }
        String[] parts = request.qrToken().trim().split(":");
        if (parts.length != 4) {
            throw new IllegalArgumentException("Format QR token tidak valid.");
        }
        long siteId = Long.parseLong(parts[0]);
        long deviceId = Long.parseLong(parts[1]);
        long slot = Long.parseLong(parts[2]);
        String sig = parts[3];

        QrKioskDeviceRow device = repository.findQrDeviceById(tenantId, deviceId)
                .orElseThrow(() -> new IllegalArgumentException("Perangkat QR Kiosk tidak ditemukan."));
        if (!"ACTIVE".equals(device.status())) {
            throw new AccessDeniedException("Perangkat QR Kiosk telah dicabut (REVOKED).");
        }
        if (device.siteId() != siteId) {
            throw new IllegalArgumentException("QR token tidak sesuai site perangkat.");
        }

        long currentSlot = now.getEpochSecond() / device.rotationSeconds();
        if (Math.abs(currentSlot - slot) > 1) {
            throw new IllegalArgumentException("QR token sudah kedaluwarsa.");
        }

        String expectedSig = sign(device.secretHash(), siteId + ":" + deviceId + ":" + slot);
        if (!MessageDigest.isEqual(expectedSig.getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Signature QR token tidak valid.");
        }
        return new ValidationResult(siteId, null);
    }

    public static String generateToken(String secretHash, long siteId, long deviceId, int rotationSeconds, Instant now) {
        long slot = now.getEpochSecond() / rotationSeconds;
        String payload = siteId + ":" + deviceId + ":" + slot;
        return payload + ":" + sign(secretHash, payload);
    }

    private static String sign(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Gagal memvalidasi HMAC QR", ex);
        }
    }
}
