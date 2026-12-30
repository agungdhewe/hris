package hris.hrms.employee.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FileValidationUtilTest {

    @Test
    void shouldAcceptValidJpegAndPdfMagicBytes() {
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
        var photoRes = FileValidationUtil.validate("PROFILE_PHOTO", jpeg);
        assertEquals("image/jpeg", photoRes.detectedMimeType());

        byte[] pdf = "%PDF-1.7\n...".getBytes();
        var docRes = FileValidationUtil.validate("KTP", pdf);
        assertEquals("application/pdf", docRes.detectedMimeType());
    }

    @Test
    void shouldRejectSpoofedExecutableOrOversizedFile() {
        // TC-EMP-N02: .exe (MZ header) disamarkan jadi .pdf
        byte[] exeBytes = new byte[]{'M', 'Z', 0x00, 0x01, 0x02};
        assertThrows(IllegalArgumentException.class, () -> FileValidationUtil.validate("KTP", exeBytes));

        // PDF tidak boleh untuk PROFILE_PHOTO
        byte[] pdf = "%PDF-1.7\n...".getBytes();
        assertThrows(IllegalArgumentException.class, () -> FileValidationUtil.validate("PROFILE_PHOTO", pdf));

        // Foto > 2 MB ditolak
        byte[] bigJpeg = new byte[(int) FileValidationUtil.MAX_PHOTO_BYTES + 10];
        bigJpeg[0] = (byte) 0xFF;
        bigJpeg[1] = (byte) 0xD8;
        bigJpeg[2] = (byte) 0xFF;
        assertThrows(IllegalArgumentException.class, () -> FileValidationUtil.validate("PROFILE_PHOTO", bigJpeg));
    }
}
