package hris.hrms.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record OnboardingCompleteRequest(
        @NotBlank(message = "Token undangan wajib diisi")
        String token,
        @NotBlank(message = "Username wajib diisi")
        @Pattern(
                regexp = "^[A-Za-z0-9._-]{3,30}$",
                message = "Username harus 3-30 karakter (huruf, angka, titik, garis bawah, atau strip)"
        )
        String username,
        @NotBlank(message = "Password wajib diisi")
        String password
) {
}
