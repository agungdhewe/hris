package hris.hrms.payroll.dto;

import hris.hrms.payroll.domain.PayrollModels.PayrollLineRow;
import hris.hrms.payroll.domain.PayrollModels.PayrollRunEmployeeRow;
import hris.hrms.payroll.domain.PayrollModels.PayrollRunRow;
import hris.hrms.payroll.domain.PayrollModels.PayrollRunSnapshotRow;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class PayrollDtos {

    private PayrollDtos() {
    }

    public record CreatePayrollPeriodRequest(
            @NotNull Long companyId,
            @NotNull Long payGroupId,
            @Min(2020) @Max(2100) int periodYear,
            @Min(1) @Max(12) int periodMonth,
            @Min(1) int periodSeq,
            @NotNull LocalDate attendanceStart,
            @NotNull LocalDate attendanceCutoff,
            @NotNull LocalDate payPeriodStart,
            @NotNull LocalDate payPeriodEnd,
            @NotNull LocalDate payDate
    ) {
    }

    public record CreatePayrollRunRequest(
            @NotNull Long payrollPeriodId,
            @NotBlank String runType,
            @Size(max = 50) String runCode,
            String publishMode,
            Instant scheduledPublishAt
    ) {
    }

    public record CalculatePayrollRequest(
            String prorataMethod,
            Integer fixedDivisor,
            Integer roundingMultiple,
            List<Long> employmentIds,
            boolean finalPayrollForExiting
    ) {
    }

    public record LockPayrollRequest(
            boolean exitOverride,
            @Size(max = 1000) String exitOverrideReason
    ) {
    }

    public record ReopenPayrollRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }

    public record CancelPayrollRunRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }

    public record PublishPayslipsRequest(
            Instant scheduledPublishAt
    ) {
    }

    public record CreateAdjustmentRequest(
            @NotNull Long employmentId,
            @NotNull Long referencePeriodId,
            Long targetRunId,
            @NotNull Long payrollComponentId,
            @NotNull BigDecimal amount,
            @NotBlank @Size(max = 1000) String reason
    ) {
    }

    public record PayrollRunDetailResponse(
            PayrollRunRow run,
            List<PayrollRunEmployeeRow> employees,
            List<PayrollLineRow> lines,
            List<PayrollRunSnapshotRow> snapshots
    ) {
    }
}
