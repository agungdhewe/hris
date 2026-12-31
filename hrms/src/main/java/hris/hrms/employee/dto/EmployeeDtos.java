package hris.hrms.employee.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record EmployeeDtos() {

    public record CreateEmployeeRequest(
            @NotBlank @Size(max = 150) String fullName,
            LocalDate birthDate,
            String gender,
            @Email String personalEmail,
            String phone,
            String address,
            @NotBlank String nik,
            String npwp,
            String noKk,
            String bpjsKesNo,
            String bpjsTkNo,
            @NotNull Long employerCompanyId,
            @NotBlank @Size(max = 50) String employeeCode,
            @NotBlank String employmentType,
            @NotNull LocalDate joinDate,
            LocalDate endDate,
            @NotNull Long payGroupId,
            String taxCategory,
            String taxMethod,
            String ptkpStatus,
            String bankCode,
            String accountHolderName,
            String accountNumber,
            Long workCompanyId,
            Long siteId,
            Long unitId,
            Long positionId,
            Long managerUserAccountId,
            boolean rehire
    ) {}

    public record EmployeeGridItem(
            long employmentId,
            long personId,
            long employerCompanyId,
            String employeeCode,
            String fullName,
            String employmentStatus,
            String nikMasked,
            Long workCompanyId,
            Long siteId,
            boolean hasUserAccount
    ) {}

    public record BankAccountMaskedDto(
            long id,
            String bankCode,
            String accountHolderName,
            String accountNumberMasked,
            boolean primary,
            boolean active
    ) {}

    public record EmployeeDetailResponse(
            long employmentId,
            long personId,
            long employerCompanyId,
            String employeeCode,
            String fullName,
            String personalEmail,
            String phoneMasked,
            String nikMasked,
            String npwpMasked,
            String employmentType,
            String employmentStatus,
            LocalDate joinDate,
            LocalDate endDate,
            long payGroupId,
            String taxCategory,
            String taxMethod,
            String ptkpStatus,
            Long workCompanyId,
            Long siteId,
            Long unitId,
            Long positionId,
            Long managerUserAccountId,
            boolean hasUserAccount,
            Long userAccountId,
            List<BankAccountMaskedDto> bankAccounts
    ) {}

    public record ClientSupervisorEmployeeItem(
            long employmentId,
            String employeeCode,
            String fullName,
            Long siteId,
            Long unitId,
            Long positionId,
            String assignmentStatus
    ) {}

    public record UpdateEmploymentTaxRequest(
            @NotNull Long payGroupId,
            String taxCategory,
            @NotBlank String taxMethod,
            String ptkpStatus,
            LocalDate effectiveDate,
            @NotNull Integer version
    ) {}

    public record AddBankAccountRequest(
            @NotBlank @Size(max = 20) String bankCode,
            @NotBlank @Size(max = 150) String accountHolderName,
            @NotBlank String accountNumber,
            boolean primary,
            LocalDate effectiveDate
    ) {}

    public record CreateAssignmentRequest(
            Long workCompanyId,
            Long siteId,
            Long unitId,
            Long positionId,
            Long managerUserAccountId,
            @NotNull LocalDate validFrom,
            LocalDate validTo
    ) {}

    public record TerminateEmploymentRequest(
            @NotBlank String status,
            @NotNull LocalDate endDate,
            @NotBlank String reason
    ) {}

    public record UnmaskPiiResponse(String field, String value) {}

    public record DocumentUploadResponse(
            long id,
            String docCategory,
            String originalFilename,
            String mimeType,
            long sizeBytes,
            String scanStatus
    ) {}

    public record AllowedSiteRow(
            long id,
            long tenantId,
            long employmentId,
            long siteId,
            LocalDate validFrom,
            LocalDate validTo,
            boolean active
    ) {}

    public record UpsertAllowedSiteRequest(
            @NotNull Long siteId,
            @NotNull LocalDate validFrom,
            LocalDate validTo
    ) {}

    public record AllowedCompanyRow(
            long id,
            long tenantId,
            long employmentId,
            long companyId,
            LocalDate validFrom,
            LocalDate validTo,
            boolean active
    ) {}

    public record UpsertAllowedCompanyRequest(
            @NotNull Long companyId,
            @NotNull LocalDate validFrom,
            LocalDate validTo
    ) {}

    public record DeactivateAllowedRelationRequest(
            @NotBlank @Size(max = 500) String reason
    ) {}
}
