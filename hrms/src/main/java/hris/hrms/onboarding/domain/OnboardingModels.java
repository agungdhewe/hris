package hris.hrms.onboarding.domain;

import java.time.Instant;
import java.time.LocalDate;

public final class OnboardingModels {

    private OnboardingModels() {
    }

    public record OnboardingTemplateRow(
            long id,
            long tenantId,
            Long companyId,
            String code,
            String name,
            String employmentType,
            boolean isActive,
            Instant createdAt
    ) {
    }

    public record OnboardingTemplateItemRow(
            long id,
            long tenantId,
            long templateId,
            String taskName,
            Long picUnitId,
            String picRole,
            int dueOffsetDays,
            boolean isMandatory,
            int sortOrder
    ) {
    }

    public record OnboardingCaseRow(
            long id,
            long tenantId,
            long companyId,
            long employmentId,
            String employeeCode,
            String employeeName,
            Long templateId,
            String status,
            LocalDate startDate,
            LocalDate targetCompletionDate,
            Instant completedAt,
            Instant cancelledAt,
            String cancelReason,
            Instant createdAt
    ) {
    }

    public record OnboardingTaskRow(
            long id,
            long tenantId,
            long caseId,
            Long templateItemId,
            String taskName,
            Long picUnitId,
            String picRole,
            LocalDate dueDate,
            boolean isMandatory,
            String status,
            String waivedReason,
            Long completedBy,
            Instant completedAt,
            Long attachmentDocId,
            String notes,
            int sortOrder
    ) {
    }
}
