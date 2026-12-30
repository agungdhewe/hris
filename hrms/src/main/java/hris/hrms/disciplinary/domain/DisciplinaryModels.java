package hris.hrms.disciplinary.domain;

import java.time.Instant;
import java.time.LocalDate;

public final class DisciplinaryModels {

    private DisciplinaryModels() {
    }

    public record DisciplinaryPolicySnapshot(
            long id,
            long tenantId,
            Long companyId,
            String levelCode,
            String levelName,
            int validityMonths,
            String promotionEffect,
            String salaryEffect,
            String mutationEffect,
            String bonusEffect,
            boolean requireOverrideApproval
    ) {
    }

    public record DisciplinaryRecordRow(
            long id,
            long tenantId,
            long employerCompanyId,
            long employmentId,
            String employeeCode,
            String employeeName,
            long policyId,
            String levelCode,
            LocalDate issueDate,
            LocalDate startDate,
            LocalDate endDate,
            String reason,
            Long evidenceDocId,
            String status,
            String revokedReason,
            Long revokedBy,
            Instant revokedAt,
            Instant createdAt
    ) {
    }

    public record ActiveSpEffectSummary(
            boolean hasActiveSp,
            String highestLevelCode,
            String promotionEffect,
            String salaryEffect,
            String mutationEffect,
            boolean requireOverrideApproval
    ) {
        public static ActiveSpEffectSummary none() {
            return new ActiveSpEffectSummary(false, null, "NONE", "NONE", "NONE", false);
        }
    }
}
