package hris.hrms.disciplinary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public final class DisciplinaryDtos {

    private DisciplinaryDtos() {
    }

    public record IssueDisciplinaryRequest(
            @NotNull Long employmentId,
            @NotNull Long policyId,
            @NotNull LocalDate issueDate,
            LocalDate startDate,
            @NotBlank @Size(max = 2000) String reason,
            Long evidenceDocId
    ) {
    }

    public record RevokeDisciplinaryRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }
}
