package hris.hrms.payroll.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class PayrollModels {

    private PayrollModels() {
    }

    public record PayrollPeriodRow(
            long id,
            long tenantId,
            long companyId,
            long payGroupId,
            int periodYear,
            int periodMonth,
            int periodSeq,
            String periodCode,
            LocalDate attendanceStart,
            LocalDate attendanceCutoff,
            LocalDate payPeriodStart,
            LocalDate payPeriodEnd,
            LocalDate payDate,
            String status,
            Instant createdAt
    ) {
    }

    public record PayrollRunRow(
            long id,
            long tenantId,
            long companyId,
            long payGroupId,
            long payrollPeriodId,
            String runType,
            String runCode,
            String status,
            BigDecimal totalGross,
            BigDecimal totalDeduction,
            BigDecimal totalNet,
            int employeeCount,
            String publishMode,
            Instant publishedAt,
            Instant scheduledPublishAt,
            String reopenReason,
            Instant reopenedAt,
            Instant createdAt
    ) {
    }

    public record PayrollRunEmployeeRow(
            long id,
            long tenantId,
            long payrollRunId,
            long employmentId,
            String employeeCode,
            String employeeName,
            BigDecimal grossPay,
            BigDecimal taxableGross,
            BigDecimal pph21Amount,
            BigDecimal bpjsEmployeeTotal,
            BigDecimal bpjsEmployerTotal,
            BigDecimal totalDeduction,
            BigDecimal netPay,
            BigDecimal carryForwardDeduction,
            boolean isFinalPayroll,
            boolean exitOverrideUsed
    ) {
    }

    public record PayrollLineRow(
            long id,
            long tenantId,
            long payrollRunId,
            long employmentId,
            Long payrollComponentId,
            String componentCode,
            String componentName,
            String componentCategory,
            BigDecimal amount,
            BigDecimal carryForwardAmount,
            Long referencePeriodId,
            String notes
    ) {
    }

    public record PayrollRunSnapshotRow(
            long id,
            long tenantId,
            long payrollRunId,
            long employmentId,
            Long siteId,
            long taxOfficeId,
            String ptkpStatus,
            String taxCategory,
            String taxMethod,
            String snapshotJson
    ) {
    }

    public record PayrollAdjustmentRow(
            long id,
            long tenantId,
            long employmentId,
            long referencePeriodId,
            Long targetRunId,
            long payrollComponentId,
            BigDecimal amount,
            String reason,
            String status,
            Long approvedBy,
            Instant createdAt
    ) {
    }

    public record PayslipDocumentRow(
            long id,
            long tenantId,
            long payrollRunId,
            long employmentId,
            String storageKey,
            boolean isPublished,
            Instant publishedAt
    ) {
    }

    public record TaxOfficeRecapRow(
            long taxOfficeId,
            String kppCode,
            String kppName,
            int employeeCount,
            BigDecimal totalGross,
            BigDecimal totalTaxableGross,
            BigDecimal totalPph21
    ) {
    }
}
