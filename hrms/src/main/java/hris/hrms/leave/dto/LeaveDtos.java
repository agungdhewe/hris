package hris.hrms.leave.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record LeaveDtos() {

    public record CreateLeaveTypeRequest(
            Long companyId,
            @NotBlank String code,
            @NotBlank String name,
            @NotBlank String behaviorCategory,
            String accrualMethod,
            @NotNull @DecimalMin("0.00") BigDecimal defaultQuota,
            BigDecimal carryForwardMax,
            Integer expireMonth,
            boolean allowHalfDay,
            String dayCountBasis,
            boolean allowNegativeBalance,
            BigDecimal maxNegativeDays,
            boolean requireAdvanceExtraApproval,
            boolean requireAttachment,
            Integer requireAttachmentAfterDays,
            BigDecimal maxDaysPerRequest,
            @Min(1) @Max(3) int approvalLevels
    ) {}

    public record GrantLeaveBalanceRequest(
            @NotNull Long employmentId,
            @NotNull Long leaveTypeId,
            @Min(2000) int periodYear,
            @NotNull BigDecimal amount,
            @NotBlank String reason
    ) {}

    public record SubmitLeaveRequest(
            @NotNull Long employmentId,
            @NotNull Long leaveTypeId,
            @NotBlank String requestKind,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            LocalTime startTime,
            LocalTime endTime,
            @NotNull @DecimalMin("0.25") BigDecimal totalDays,
            String reason,
            Long attachmentDocId,
            @NotNull List<Long> approverUserIds
    ) {}

    public record ApprovalActionRequest(
            @NotBlank String action,
            String reason
    ) {}

    public record ResubmitLeaveRequest(
            @NotBlank String reason,
            Long attachmentDocId
    ) {}

    public record CancelLeaveRequest(
            @NotBlank(message = "Alasan pembatalan wajib diisi") String reason
    ) {}

    public record CreateDelegationRequest(
            @NotNull Long delegatorUserId,
            @NotNull Long delegateUserId,
            @NotNull List<String> requestTypes,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate
    ) {}
}
