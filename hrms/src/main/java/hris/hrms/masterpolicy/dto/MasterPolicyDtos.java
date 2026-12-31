package hris.hrms.masterpolicy.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * DTO request/response untuk modul {@code master-policy}.
 */
public record MasterPolicyDtos() {

    public record CreateCompanyRequest(
            @NotBlank @Size(max = 50) String companyCode,
            @NotBlank @Size(max = 150) String name,
            @NotBlank String companyType
    ) {}

    public record UpdateCompanyRequest(
            @NotBlank @Size(max = 150) String name,
            @NotBlank String companyType,
            @NotNull Integer version
    ) {}

    public record DeactivateRequest(
            @NotBlank(message = "Alasan penonaktifan wajib diisi") String reason
    ) {}

    public record CreateTaxOfficeRequest(
            @NotNull Long companyId,
            @NotBlank @Size(max = 50) String taxOfficeCode,
            @Size(max = 20) String kppCode,
            @NotBlank @Size(max = 150) String kppName,
            @Size(max = 32) String npwpBranch,
            @Size(max = 32) String nitku
    ) {}

    public record UpdateTaxOfficeRequest(
            @Size(max = 20) String kppCode,
            @NotBlank @Size(max = 150) String kppName,
            @Size(max = 32) String npwpBranch,
            @Size(max = 32) String nitku,
            @NotNull Integer version
    ) {}

    public record CreateSiteRequest(
            @NotNull Long companyId,
            Long taxOfficeId,
            @NotBlank @Size(max = 50) String siteCode,
            @NotBlank @Size(max = 150) String name,
            @Size(max = 100) String city,
            String address,
            @NotBlank @Size(max = 64) String timezone,
            boolean headOffice
    ) {}

    public record UpdateSiteRequest(
            Long taxOfficeId,
            @NotBlank @Size(max = 150) String name,
            @Size(max = 100) String city,
            String address,
            @NotBlank @Size(max = 64) String timezone,
            boolean headOffice,
            @NotNull Integer version
    ) {}

    public record CreateSiteUmkRequest(
            @NotNull @DecimalMin(value = "0.00", message = "Nilai UMK tidak boleh negatif") BigDecimal amount,
            @NotNull LocalDate effectiveDate
    ) {}

    public record CreateOrgUnitRequest(
            @NotNull Long companyId,
            Long parentUnitId,
            @NotBlank @Size(max = 50) String unitCode,
            @NotBlank @Size(max = 150) String name
    ) {}

    public record UpdateOrgUnitRequest(
            Long parentUnitId,
            @NotBlank @Size(max = 150) String name,
            @NotNull Integer version
    ) {}

    public record CreateJobPositionRequest(
            @NotNull Long companyId,
            @NotBlank @Size(max = 50) String positionCode,
            @NotBlank @Size(max = 150) String name,
            @Size(max = 30) String gradeCode
    ) {}

    public record UpdateJobPositionRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 30) String gradeCode,
            @NotNull Integer version
    ) {}

    public record CreatePayGroupRequest(
            @NotNull Long companyId,
            @NotBlank @Size(max = 50) String payGroupCode,
            @NotBlank @Size(max = 120) String name,
            @NotBlank String frequency,
            @Min(1) @Max(31) int attendanceCutoffDay,
            @Min(1) @Max(31) int payDay,
            String holidayPayDateRule
    ) {}

    public record UpdatePayGroupRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank String frequency,
            @Min(1) @Max(31) int attendanceCutoffDay,
            @Min(1) @Max(31) int payDay,
            String holidayPayDateRule,
            @NotNull Integer version
    ) {}

    public record UpsertModuleToggleRequest(
            Long companyId,
            @NotBlank @Size(max = 50) String moduleCode,
            boolean enabled
    ) {}

    public record CreateHolidayRequest(
            Long companyId,
            Long siteId,
            @NotNull LocalDate holidayDate,
            @NotBlank @Size(max = 30) String holidayType,
            @NotBlank @Size(max = 150) String name
    ) {}

    public record UpsertPolicySettingRequest(
            Long companyId,
            Long siteId,
            Long payGroupId,
            @NotBlank @Size(max = 100) String policyKey,
            @NotNull Map<String, Object> policyValue,
            @NotNull LocalDate effectiveDate,
            Integer expectedVersion
    ) {}

    public record UpsertDisciplinaryLevelPolicyRequest(
            Long companyId,
            @NotBlank @Size(max = 30) String levelCode,
            @NotBlank @Size(max = 100) String levelName,
            @Min(1) int validityMonths,
            @NotBlank String promotionEffect,
            @NotBlank String salaryEffect,
            @NotBlank String mutationEffect,
            @NotBlank String bonusEffect,
            boolean requireOverrideApproval
    ) {}

    public record CreateExitClearanceTemplateRequest(
            Long companyId,
            @NotBlank @Size(max = 50) String unitCode,
            @NotBlank @Size(max = 150) String itemName,
            @NotBlank @Size(max = 40) String ownerRole,
            boolean mandatory
    ) {}

    public record CreateAnnouncementRequest(
            Long companyId,
            Long targetSiteId,
            Long targetUnitId,
            @NotBlank @Size(max = 200) String title,
            @NotBlank String body,
            Instant publishedAt,
            Instant expiresAt
    ) {}

    public record CompanySummary(long id, String code, String name) {}

    public record OrgUnitNode(
            long id,
            Long parentUnitId,
            String unitCode,
            String name,
            boolean active,
            List<OrgUnitNode> children
    ) {}

    public record CompanyDetailResponse(
            hris.hrms.masterpolicy.domain.MasterPolicyModels.CompanyRow company,
            List<OrgUnitNode> orgUnits
    ) {}

    public record UiUserSummary(
            String username,
            String fullName,
            String email,
            List<String> roles,
            boolean mfaEnabled,
            boolean hasProfilePhoto
    ) {}

    public record UiContextResponse(
            String appTitle,
            String appVersion,
            long tenantId,
            String tenantCode,
            UiUserSummary user,
            List<CompanySummary> allowedCompanies,
            int companyCount,
            Long activeCompanyId,
            int siteCount,
            boolean showCompanyPicker,
            boolean showSitePicker,
            Map<String, Boolean> enabledModules,
            List<String> roles,
            Map<String, hris.hrms.rbac.dto.RbacDtos.MenuPermissionFlags> menuPermissions
    ) {}
}
