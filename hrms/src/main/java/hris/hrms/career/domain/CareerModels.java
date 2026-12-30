package hris.hrms.career.domain;

import java.time.Instant;
import java.time.LocalDate;

public final class CareerModels {

    private CareerModels() {
    }

    public record CareerHistoryRow(
            long id,
            long tenantId,
            long companyId,
            long employmentId,
            String employeeCode,
            String employeeName,
            int sequenceNo,
            String changeType,
            LocalDate effectiveDate,
            Long oldUnitId,
            Long newUnitId,
            Long oldPositionId,
            Long newPositionId,
            String oldGrade,
            String newGrade,
            String oldEmploymentType,
            String newEmploymentType,
            String skNumber,
            Long skDocId,
            String status,
            String spOverrideReason,
            String notes,
            Instant appliedAt,
            Instant createdAt
    ) {
    }
}
