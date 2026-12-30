package hris.hrms.mutation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public final class MutationDtos {

    private MutationDtos() {
    }

    public record CreateMutationRequest(
            @NotNull Long employmentId,
            @NotBlank String mutationType,
            @NotNull LocalDate effectiveDate,
            @NotNull Long toCompanyId,
            Long toSiteId,
            Long toUnitId,
            Long toPositionId,
            Long toManagerUserId,
            String pendingApprovalPolicy,
            @Size(max = 1000) String spOverrideReason,
            @Size(max = 1000) String notes
    ) {
    }

    public record CancelMutationRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }
}
