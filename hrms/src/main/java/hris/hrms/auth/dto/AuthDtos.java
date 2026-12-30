package hris.hrms.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record AuthDtos() {

    public record OnboardingTokenValidationResponse(boolean valid, String email, String roleCode, String message) {}

    public record OnboardingCompleteResponse(long userId, String username, boolean mfaEnrollmentRequired, String redirectUrl) {}

    public record ForgotPasswordRequest(String tenantCode, @NotBlank(message = "Email atau username wajib diisi") String identifier) {}

    public record NeutralMessageResponse(String message) {}

    public record ResetPasswordRequest(
            @NotBlank(message = "Token reset wajib diisi") String token,
            @NotBlank(message = "Password baru wajib diisi") String newPassword,
            String confirmPassword
    ) {
        public ResetPasswordRequest(String token, String newPassword) {
            this(token, newPassword, newPassword);
        }

        @AssertTrue(message = "Konfirmasi password harus sama dengan password baru.")
        public boolean isConfirmPassword() {
            return confirmPassword == null || confirmPassword.equals(newPassword);
        }
    }

    public record MfaEnrollInitResponse(String secretBase32, String otpauthUri, String qrDataUri) {
        public MfaEnrollInitResponse(String secretBase32, String otpauthUri) {
            this(secretBase32, otpauthUri, null);
        }
    }

    public record MfaCodeRequest(
            @NotBlank(message = "Kode OTP wajib diisi")
            @Pattern(regexp = "^[0-9]{6}$", message = "Kode OTP harus 6 digit angka")
            String code
    ) {}

    public record MfaVerifyResponse(boolean verified, String redirectUrl) {}
}
