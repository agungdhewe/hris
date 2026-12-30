package hris.hrms.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateInviteRequest(
        Long personId,
        @NotBlank(message = "Email wajib diisi")
        @Email(message = "Format email tidak valid")
        @Size(max = 150, message = "Email maksimal 150 karakter")
        String email,
        @NotBlank(message = "Role wajib dipilih")
        @Size(max = 40)
        String roleCode,
        @NotBlank(message = "Scope wajib dipilih")
        String scopeType,
        Long scopeCompanyId,
        Long scopeSiteId,
        Long scopeUnitId
) {
}
