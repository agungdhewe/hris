package hris.hrms.masterpolicy.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;

/**
 * Model domain untuk modul master-policy.
 */
public record MasterPolicyModels() {

    public static final Set<String> FORBIDDEN_POLICY_KEYS = Set.of(
            "field_encryption_key", "field_encryption_key_v1", "field_blind_index_key",
            "smtp_password", "smtp_username", "rustfs_secret_key", "rustfs_access_key",
            "mfa_secret", "jwt_secret", "api_secret"
    );

    public static boolean isForbiddenSecretKey(String key) {
        if (key == null) {
            return false;
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        if (FORBIDDEN_POLICY_KEYS.contains(norm)) {
            return true;
        }
        return norm.contains("encryption_key") || norm.contains("smtp_password") || norm.contains("secret_key");
    }

    public record CompanyRow(
            long id,
            long tenantId,
            String companyCode,
            String name,
            String companyType,
            boolean active,
            int version
    ) {}

    public record TaxOfficeRow(
            long id,
            long tenantId,
            long companyId,
            String taxOfficeCode,
            String kppCode,
            String kppName,
            String npwpBranch,
            String nitku,
            boolean active,
            int version
    ) {}

    public record SiteRow(
            long id,
            long tenantId,
            long companyId,
            Long taxOfficeId,
            String siteCode,
            String name,
            String city,
            String address,
            String timezone,
            boolean headOffice,
            boolean active,
            int version
    ) {}

    public record SiteUmkRow(
            long id,
            long tenantId,
            long siteId,
            BigDecimal amount,
            LocalDate effectiveDate
    ) {}

    public record ModuleToggleRow(
            long id,
            long tenantId,
            Long companyId,
            String moduleCode,
            boolean enabled
    ) {}

    public record HolidayRow(
            long id,
            long tenantId,
            Long companyId,
            Long siteId,
            LocalDate holidayDate,
            String holidayType,
            String name
    ) {}

    public record PayGroupRow(
            long id,
            long tenantId,
            long companyId,
            String payGroupCode,
            String name,
            String frequency,
            int attendanceCutoffDay,
            int payDay,
            String holidayPayDateRule,
            boolean active,
            int version
    ) {}

    public record PolicySettingRow(
            long id,
            long tenantId,
            Long companyId,
            Long siteId,
            Long payGroupId,
            String policyKey,
            String policyValueJson,
            LocalDate effectiveDate,
            int version
    ) {}

    public record DisciplinaryLevelPolicyRow(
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
            boolean requireOverrideApproval,
            boolean active,
            int version
    ) {}

    public record ExitClearanceTemplateRow(
            long id,
            long tenantId,
            Long companyId,
            String unitCode,
            String itemName,
            String ownerRole,
            boolean mandatory,
            boolean active,
            int version
    ) {}

    public record OrgUnitRow(
            long id,
            long tenantId,
            long companyId,
            Long parentUnitId,
            String unitCode,
            String name,
            boolean active,
            int version
    ) {}

    public record JobPositionRow(
            long id,
            long tenantId,
            long companyId,
            String positionCode,
            String name,
            String gradeCode,
            boolean active,
            int version
    ) {}

    public record AnnouncementRow(
            long id,
            long tenantId,
            Long companyId,
            Long targetSiteId,
            Long targetUnitId,
            String title,
            String body,
            Instant publishedAt,
            Instant expiresAt,
            boolean active,
            int version
    ) {}
}
