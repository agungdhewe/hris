package hris.hrms.exitclearance.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class ExitClearanceModels {

    private ExitClearanceModels() {
    }

    public record ExitCaseRow(
            long id,
            long tenantId,
            long companyId,
            long employmentId,
            String employeeCode,
            String employeeName,
            String exitType,
            LocalDate resignSubmittedDate,
            LocalDate lastWorkingDay,
            String reason,
            String personalEmail,
            boolean personalEmailVerified,
            Long exitDocId,
            String status,
            boolean hasNegativeLeaveBalance,
            BigDecimal negativeLeaveDays,
            String overrideReason,
            Long overrideBy,
            Instant accessRevokedAt,
            Instant closedAt,
            Instant cancelledAt,
            String cancelReason,
            Instant createdAt
    ) {
    }

    public record ExitClearanceItemRow(
            long id,
            long tenantId,
            long exitCaseId,
            Long templateId,
            String itemName,
            String picUnitName,
            Long picUnitId,
            boolean isClientClearance,
            boolean isMandatory,
            String status,
            String waivedReason,
            Long clearedBy,
            Instant clearedAt,
            String notes,
            int sortOrder
    ) {
    }
}
