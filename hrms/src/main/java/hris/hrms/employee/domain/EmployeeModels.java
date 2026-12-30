package hris.hrms.employee.domain;

import java.time.Instant;
import java.time.LocalDate;

public record EmployeeModels() {

    public record PersonRow(
            long id,
            long tenantId,
            String fullName,
            LocalDate birthDate,
            String gender,
            String personalEmail,
            String phone,
            String address,
            String nikValue,
            String nikKeyVersion,
            String nikBlindIndex,
            String npwpValue,
            String npwpKeyVersion,
            String noKk,
            String bpjsKesNo,
            String bpjsTkNo,
            int version
    ) {}

    public record EmploymentRow(
            long id,
            long tenantId,
            long personId,
            long employerCompanyId,
            String employeeCode,
            String employmentType,
            String employmentStatus,
            LocalDate joinDate,
            LocalDate endDate,
            long payGroupId,
            String taxCategory,
            String taxMethod,
            String ptkpStatus,
            int version
    ) {}

    public record BankAccountRow(
            long id,
            long tenantId,
            long employmentId,
            String bankCode,
            String accountHolderName,
            String accountNumberValue,
            String accountNumberKeyVersion,
            boolean primary,
            boolean active,
            int version
    ) {}

    public record AssignmentRow(
            long id,
            long tenantId,
            long employmentId,
            Long workCompanyId,
            Long siteId,
            Long unitId,
            Long positionId,
            Long managerUserAccountId,
            boolean primary,
            String status,
            LocalDate validFrom,
            LocalDate validTo,
            int version
    ) {}

    public record PersonDocumentRow(
            long id,
            long tenantId,
            long personId,
            Long employmentId,
            String docCategory,
            String storageKey,
            String originalFilename,
            String mimeType,
            long sizeBytes,
            String scanStatus,
            boolean temporary,
            Instant createdAt
    ) {}

    public record EmergencyContactRow(
            long id,
            long tenantId,
            long personId,
            String contactName,
            String relationship,
            String phone
    ) {}

    public record SupervisorScope(Long workCompanyId, Long siteId) {}
}
