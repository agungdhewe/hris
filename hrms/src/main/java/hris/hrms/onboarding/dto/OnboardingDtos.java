package hris.hrms.onboarding.dto;

import hris.hrms.onboarding.domain.OnboardingModels.OnboardingCaseRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTaskRow;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public final class OnboardingDtos {

    private OnboardingDtos() {
    }

    public record TemplateItemInput(
            @NotBlank @Size(max = 200) String taskName,
            Long picUnitId,
            @Size(max = 50) String picRole,
            int dueOffsetDays,
            boolean isMandatory,
            int sortOrder
    ) {
    }

    public record CreateTemplateRequest(
            Long companyId,
            @NotBlank @Size(max = 50) String code,
            @NotBlank @Size(max = 150) String name,
            @Size(max = 30) String employmentType,
            @Valid List<TemplateItemInput> items
    ) {
    }

    public record CreateOnboardingCaseRequest(
            @NotNull Long employmentId,
            Long templateId,
            @NotNull LocalDate startDate,
            LocalDate targetCompletionDate
    ) {
    }

    public record UpdateOnboardingTaskRequest(
            @NotBlank String status,
            @Size(max = 1000) String waivedReason,
            Long attachmentDocId,
            @Size(max = 1000) String notes
    ) {
    }

    public record CancelOnboardingRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }

    public record OnboardingCaseDetailResponse(
            OnboardingCaseRow onboardingCase,
            List<OnboardingTaskRow> tasks
    ) {
    }
}
