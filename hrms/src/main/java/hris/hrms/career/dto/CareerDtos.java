package hris.hrms.career.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public final class CareerDtos {

    private CareerDtos() {
    }

    public record CreateCareerChangeRequest(
            @NotNull Long employmentId,
            @NotBlank String changeType,
            @NotNull LocalDate effectiveDate,
            Long newUnitId,
            Long newPositionId,
            @Size(max = 30) String newGrade,
            @Size(max = 30) String newEmploymentType,
            @Size(max = 100) String skNumber,
            Long skDocId,
            @Size(max = 1000) String spOverrideReason,
            @Size(max = 1000) String notes
    ) {
    }

    public record CancelCareerRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }
}
