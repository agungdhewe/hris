package hris.hrms.exitclearance.dto;

import hris.hrms.exitclearance.domain.ExitClearanceModels.ExitCaseRow;
import hris.hrms.exitclearance.domain.ExitClearanceModels.ExitClearanceItemRow;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public final class ExitClearanceDtos {

    private ExitClearanceDtos() {
    }

    public record CreateExitCaseRequest(
            @NotNull Long employmentId,
            @NotBlank String exitType,
            LocalDate resignSubmittedDate,
            @NotNull LocalDate lastWorkingDay,
            @Size(max = 2000) String reason,
            @Email @Size(max = 255) String personalEmail,
            boolean personalEmailVerified,
            Long exitDocId
    ) {
    }

    public record UpdateClearanceItemRequest(
            @NotBlank String status,
            @Size(max = 1000) String waivedReason,
            @Size(max = 1000) String notes
    ) {
    }

    public record CloseExitCaseRequest(
            @Size(max = 1000) String overrideReason,
            Long fallbackApproverUserId
    ) {
    }

    public record CancelExitCaseRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }

    public record ExitCaseDetailResponse(
            ExitCaseRow exitCase,
            List<ExitClearanceItemRow> items
    ) {
    }
}
