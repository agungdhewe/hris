package hris.hrms.compensation.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class CompensationModels {

    private CompensationModels() {
    }

    public record PayrollComponentRow(
            long id,
            long tenantId,
            Long companyId,
            String componentCode,
            String name,
            String category,
            boolean isProrated,
            boolean isTaxable,
            String taxMethodOverride,
            String taxDeductionType,
            boolean isBpjsBasis,
            String halfDayLeaveRule,
            int priorityOrder,
            String sourceType,
            boolean isActive,
            Instant createdAt
    ) {
    }

    public record CompensationAssignmentRow(
            long id,
            long tenantId,
            long employmentId,
            String employeeCode,
            String employeeName,
            long payrollComponentId,
            String componentCode,
            String componentName,
            String componentCategory,
            BigDecimal amount,
            LocalDate effectiveDate,
            LocalDate endDate,
            String source,
            String reason,
            String spOverrideReason,
            Instant createdAt
    ) {
    }
}
