package hris.hrms.leave.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record LeaveModels() {

    public record LeaveTypeRow(
            long id,
            long tenantId,
            Long companyId,
            String code,
            String name,
            String behaviorCategory,
            String accrualMethod,
            BigDecimal defaultQuota,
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
            int approvalLevels,
            boolean active,
            int version
    ) {}

    public record LeaveBalanceRow(
            long id,
            long tenantId,
            long employmentId,
            long leaveTypeId,
            int periodYear,
            BigDecimal entitled,
            BigDecimal carriedForward,
            BigDecimal used,
            BigDecimal reserved,
            BigDecimal minBalanceAllowed,
            int version
    ) {
        public BigDecimal available() {
            return entitled.add(carriedForward).subtract(used).subtract(reserved);
        }
    }

    public record LeaveRequestRow(
            long id,
            long tenantId,
            long employmentId,
            long leaveTypeId,
            String requestKind,
            LocalDate startDate,
            LocalDate endDate,
            LocalTime startTime,
            LocalTime endTime,
            BigDecimal totalDays,
            String status,
            boolean backdate,
            boolean advanceLeave,
            Instant submittedAt,
            Instant slaDueAt,
            Instant revisionDueAt,
            String reason,
            int version
    ) {}

    public record ApprovalStepRow(
            long id,
            long tenantId,
            String entityType,
            long entityId,
            int level,
            long assignedApproverUserId,
            Long actedByUserId,
            Long delegatedFromUserId,
            Long escalatedFromUserId,
            String status,
            String reason,
            Instant actedAt
    ) {}

    public record ApprovalDelegationRow(
            long id,
            long tenantId,
            long delegatorUserId,
            long delegateUserId,
            String requestTypesJson,
            LocalDate startDate,
            LocalDate endDate,
            String status
    ) {}
}
