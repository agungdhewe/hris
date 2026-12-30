package hris.hrms.employee.service;

import java.util.Set;

/**
 * Validator ukuran file & magic bytes / MIME aktual (BR-EMP-08, P-19).
 * Menolak file dengan ekstensi palsu (spoofed extension) seperti .exe yang diganti menjadi .pdf.
 */
public final class FileValidationUtil {

    public static final long MAX_PHOTO_BYTES = 2L * 1024 * 1024; // 2 MB
    public static final long MAX_DOCUMENT_BYTES = 5L * 1024 * 1024; // 5 MB

    private static final Set<String> PHOTO_CATEGORIES = Set.of("PROFILE_PHOTO");

    private FileValidationUtil() {
    }

    public record ValidatedFile(String detectedMimeType, long sizeBytes) {}

    public static ValidatedFile validate(String docCategory, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("File upload tidak boleh kosong.");
        }
        boolean isPhoto = docCategory != null && PHOTO_CATEGORIES.contains(docCategory.trim().toUpperCase());
        long maxBytes = isPhoto ? MAX_PHOTO_BYTES : MAX_DOCUMENT_BYTES;
        if (bytes.length > maxBytes) {
            throw new IllegalArgumentException(
                    "Ukuran file melebihi batas maksimal " + (isPhoto ? "2 MB" : "5 MB") + "."
            );
        }

        String detectedMime = detectMimeFromMagicBytes(bytes);
        if (detectedMime == null) {
            throw new IllegalArgumentException("Tipe file tidak diizinkan atau magic bytes tidak valid.");
        }
        if (isPhoto && "application/pdf".equals(detectedMime)) {
            throw new IllegalArgumentException("Foto profil hanya mendukung format JPG, PNG, atau WEBP.");
        }
        return new ValidatedFile(detectedMime, bytes.length);
    }

    public static String detectMimeFromMagicBytes(byte[] b) {
        // JPEG: FF D8 FF
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "image/png";
        }
        // WEBP: RIFF....WEBP
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        // PDF: %PDF-
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            return "application/pdf";
        }
        return null;
    }
}
