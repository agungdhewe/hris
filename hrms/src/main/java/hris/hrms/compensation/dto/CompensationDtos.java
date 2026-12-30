package hris.hrms.compensation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class CompensationDtos {

    private CompensationDtos() {
    }

    public record CreatePayrollComponentRequest(
            Long companyId,
            @NotBlank @Size(max = 50) String componentCode,
            @NotBlank @Size(max = 150) String name,
            @NotBlank String category,
            boolean isProrated,
            boolean isTaxable,
            String taxMethodOverride,
            String taxDeductionType,
            boolean isBpjsBasis,
            String halfDayLeaveRule,
            @Min(1) int priorityOrder,
            String sourceType
    ) {
    }

    public record CreateCompensationAssignmentRequest(
            @NotNull Long employmentId,
            @NotNull Long payrollComponentId,
            @NotNull @DecimalMin("0.0000") BigDecimal amount,
            @NotNull LocalDate effectiveDate,
            LocalDate endDate,
            @Size(max = 30) String source,
            @Size(max = 1000) String reason,
            @Size(max = 1000) String spOverrideReason
    ) {
    }

    public record VariableImportRow(
            @NotNull Long employmentId,
            @NotBlank String componentCode,
            @NotNull @DecimalMin("0.0000") BigDecimal amount,
            @NotNull LocalDate effectiveDate,
            @Size(max = 500) String reason
    ) {
    }

    public record VariableImportBatchRequest(
            @NotEmpty @Valid List<VariableImportRow> rows
    ) {
    }

    public record VariableImportPreviewResponse(
            int totalRows,
            int validRows,
            List<String> errors
    ) {
    }
}
