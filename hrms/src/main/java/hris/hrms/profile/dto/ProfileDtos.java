package hris.hrms.profile.dto;

import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CompanySummary;
import jakarta.validation.constraints.NotBlank;

import java.util.List;

public final class ProfileDtos {

    private ProfileDtos() {
    }

    public record ProfileResponse(
            long userId,
            String username,
            String fullName,
            String email,
            List<String> roles,
            boolean mfaEnabled,
            boolean hasProfilePhoto,
            Long activeCompanyId,
            String activeCompanyName,
            List<CompanySummary> allowedCompanies
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank String newPassword,
            @NotBlank String confirmPassword
    ) {
    }

    public record ProfilePhotoUploadResponse(
            long documentId,
            String mimeType,
            long sizeBytes,
            String scanStatus
    ) {
    }
}
