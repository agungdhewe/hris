package hris.hrms.mutation.domain;

import java.time.Instant;
import java.time.LocalDate;

public final class MutationModels {

    private MutationModels() {
    }

    public record MutationRequestRow(
            long id,
            long tenantId,
            long employmentId,
            String employeeCode,
            String employeeName,
            String mutationType,
            LocalDate effectiveDate,
            long fromCompanyId,
            long toCompanyId,
            Long fromSiteId,
            Long toSiteId,
            Long fromUnitId,
            Long toUnitId,
            Long fromPositionId,
            Long toPositionId,
            Long fromManagerUserId,
            Long toManagerUserId,
            String pendingApprovalPolicy,
            String status,
            String spOverrideReason,
            String notes,
            Instant appliedAt,
            Instant createdAt
    ) {
    }
}
