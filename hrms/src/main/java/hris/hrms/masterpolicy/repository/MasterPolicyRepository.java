package hris.hrms.masterpolicy.repository;

import hris.hrms.masterpolicy.domain.MasterPolicyModels.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Repositori akses data seluruh entitas {@code master-policy} dengan RLS aktif,
 * optimistic locking, row lock {@code FOR UPDATE}, dan whitelist {@code ORDER BY}.
 */
@Repository
public class MasterPolicyRepository {

    private static final Map<String, String> COMPANY_SORT = Map.of(
            "id", "id",
            "companyCode", "company_code",
            "name", "name"
    );

    private static final Map<String, String> SITE_SORT = Map.of(
            "id", "id",
            "siteCode", "site_code",
            "name", "name",
            "city", "city"
    );

    private static final Map<String, String> PAY_GROUP_SORT = Map.of(
            "id", "id",
            "payGroupCode", "pay_group_code",
            "name", "name"
    );

    private final JdbcTemplate jdbcTemplate;

    public MasterPolicyRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    // --- Company ---

    public List<CompanyRow> listCompanies(long tenantId, String sortBy, String sortDir, int limit, int offset) {
        String orderCol = resolveSortColumn(COMPANY_SORT, sortBy, "id");
        String dir = resolveSortDir(sortDir);
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_code, name, company_type, is_active, version "
                        + "FROM hrms.company WHERE tenant_id = ? "
                        + "ORDER BY " + orderCol + " " + dir + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapCompany(rs),
                tenantId, limit, offset
        );
    }

    public Optional<CompanyRow> findCompanyById(long tenantId, long companyId) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_code, name, company_type, is_active, version "
                        + "FROM hrms.company WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> mapCompany(rs),
                tenantId, companyId
        ).stream().findFirst();
    }

    public void lockCompanyForUpdate(long tenantId, long companyId) {
        jdbcTemplate.queryForObject(
                "SELECT id FROM hrms.company WHERE tenant_id = ? AND id = ? FOR UPDATE",
                Long.class,
                tenantId, companyId
        );
    }

    public long insertCompany(long tenantId, String code, String name, String type, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.company (tenant_id, company_code, name, company_type, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, code, name, type, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public int updateCompany(long tenantId, long id, String name, String type, int expectedVersion, long actorId, Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.company
                SET name = ?, company_type = ?, updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ? AND version = ?
                """,
                name, type, Timestamp.from(now), actorId, tenantId, id, expectedVersion
        );
    }

    public int deactivateCompany(long tenantId, long id, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.company SET is_active = false, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND is_active = true",
                Timestamp.from(now), actorId, tenantId, id
        );
    }

    public int countActiveCompanies(long tenantId) {
        Integer cnt = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM hrms.company WHERE tenant_id = ? AND is_active = true",
                Integer.class,
                tenantId
        );
        return cnt != null ? cnt : 0;
    }

    public boolean isCompanyReferenced(long tenantId, long companyId) {
        Boolean ref = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS(
                    SELECT 1 FROM hrms.employment WHERE tenant_id = ? AND employer_company_id = ?
                    UNION ALL
                    SELECT 1 FROM hrms.assignment WHERE tenant_id = ? AND work_company_id = ?
                )
                """,
                Boolean.class,
                tenantId, companyId, tenantId, companyId
        );
        return Boolean.TRUE.equals(ref);
    }

    // --- Tax Office ---

    public List<TaxOfficeRow> listTaxOffices(long tenantId, Long companyId, int limit, int offset) {
        if (companyId != null) {
            return jdbcTemplate.query(
                    "SELECT id, tenant_id, company_id, tax_office_code, kpp_code, kpp_name, npwp_branch, nitku, is_active, version "
                            + "FROM hrms.tax_office WHERE tenant_id = ? AND company_id = ? ORDER BY id LIMIT ? OFFSET ?",
                    (rs, rowNum) -> mapTaxOffice(rs),
                    tenantId, companyId, limit, offset
            );
        }
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, tax_office_code, kpp_code, kpp_name, npwp_branch, nitku, is_active, version "
                        + "FROM hrms.tax_office WHERE tenant_id = ? ORDER BY id LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapTaxOffice(rs),
                tenantId, limit, offset
        );
    }

    public Optional<TaxOfficeRow> findTaxOfficeById(long tenantId, long id) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, tax_office_code, kpp_code, kpp_name, npwp_branch, nitku, is_active, version "
                        + "FROM hrms.tax_office WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> mapTaxOffice(rs),
                tenantId, id
        ).stream().findFirst();
    }

    public long insertTaxOffice(
            long tenantId, long companyId, String code, String kppCode, String kppName,
            String npwpBranch, String nitku, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.tax_office (
                    tenant_id, company_id, tax_office_code, kpp_code, kpp_name, npwp_branch, nitku,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, code, kppCode, kppName, npwpBranch, nitku,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public int updateTaxOffice(
            long tenantId, long id, String kppCode, String kppName, String npwpBranch, String nitku,
            int expectedVersion, long actorId, Instant now
    ) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.tax_office
                SET kpp_code = ?, kpp_name = ?, npwp_branch = ?, nitku = ?,
                    updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ? AND version = ?
                """,
                kppCode, kppName, npwpBranch, nitku, Timestamp.from(now), actorId, tenantId, id, expectedVersion
        );
    }

    public int deactivateTaxOffice(long tenantId, long id, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.tax_office SET is_active = false, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND is_active = true",
                Timestamp.from(now), actorId, tenantId, id
        );
    }

    // --- Site & UMK ---

    public List<SiteRow> listSites(long tenantId, Long companyId, String sortBy, String sortDir, int limit, int offset) {
        String orderCol = resolveSortColumn(SITE_SORT, sortBy, "id");
        String dir = resolveSortDir(sortDir);
        if (companyId != null) {
            return jdbcTemplate.query(
                    "SELECT id, tenant_id, company_id, tax_office_id, site_code, name, city, address, timezone, is_head_office, is_active, version "
                            + "FROM hrms.site WHERE tenant_id = ? AND company_id = ? ORDER BY " + orderCol + " " + dir + " LIMIT ? OFFSET ?",
                    (rs, rowNum) -> mapSite(rs),
                    tenantId, companyId, limit, offset
            );
        }
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, tax_office_id, site_code, name, city, address, timezone, is_head_office, is_active, version "
                        + "FROM hrms.site WHERE tenant_id = ? ORDER BY " + orderCol + " " + dir + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapSite(rs),
                tenantId, limit, offset
        );
    }

    public Optional<SiteRow> findSiteById(long tenantId, long siteId) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, tax_office_id, site_code, name, city, address, timezone, is_head_office, is_active, version "
                        + "FROM hrms.site WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> mapSite(rs),
                tenantId, siteId
        ).stream().findFirst();
    }

    public int clearHeadOfficeForCompany(long tenantId, long companyId, long actorId, Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.site
                SET is_head_office = false, updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND company_id = ? AND is_head_office = true AND is_active = true
                """,
                Timestamp.from(now), actorId, tenantId, companyId
        );
    }

    public long insertSite(
            long tenantId, long companyId, Long taxOfficeId, String siteCode, String name,
            String city, String address, String timezone, boolean headOffice, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.site (
                    tenant_id, company_id, tax_office_id, site_code, name, city, address, timezone, is_head_office,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, taxOfficeId, siteCode, name, city, address, timezone, headOffice,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public int updateSite(
            long tenantId, long siteId, Long taxOfficeId, String name, String city, String address,
            String timezone, boolean headOffice, int expectedVersion, long actorId, Instant now
    ) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.site
                SET tax_office_id = ?, name = ?, city = ?, address = ?, timezone = ?, is_head_office = ?,
                    updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ? AND version = ?
                """,
                taxOfficeId, name, city, address, timezone, headOffice,
                Timestamp.from(now), actorId, tenantId, siteId, expectedVersion
        );
    }

    public int deactivateSite(long tenantId, long siteId, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.site SET is_active = false, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND is_active = true",
                Timestamp.from(now), actorId, tenantId, siteId
        );
    }

    public int countActiveSites(long tenantId) {
        Integer cnt = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM hrms.site WHERE tenant_id = ? AND is_active = true",
                Integer.class,
                tenantId
        );
        return cnt != null ? cnt : 0;
    }

    public boolean isSiteReferenced(long tenantId, long siteId) {
        Boolean ref = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM hrms.assignment WHERE tenant_id = ? AND site_id = ?)",
                Boolean.class,
                tenantId, siteId
        );
        return Boolean.TRUE.equals(ref);
    }

    public Optional<TaxOfficeRow> resolveEffectiveTaxOfficeForSite(long tenantId, long siteId) {
        return jdbcTemplate.query(
                """
                SELECT t.id, t.tenant_id, t.company_id, t.tax_office_code, t.kpp_code, t.kpp_name,
                       t.npwp_branch, t.nitku, t.is_active, t.version
                FROM hrms.site s
                LEFT JOIN hrms.site ho
                    ON ho.tenant_id = s.tenant_id AND ho.company_id = s.company_id
                   AND ho.is_head_office = true AND ho.is_active = true
                JOIN hrms.tax_office t
                    ON t.tenant_id = s.tenant_id AND t.id = COALESCE(s.tax_office_id, ho.tax_office_id)
                WHERE s.tenant_id = ? AND s.id = ?
                """,
                (rs, rowNum) -> mapTaxOffice(rs),
                tenantId, siteId
        ).stream().findFirst();
    }

    public long insertSiteUmk(long tenantId, long siteId, BigDecimal amount, LocalDate effectiveDate, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.site_umk_history (tenant_id, site_id, amount, effective_date, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, siteId, amount, Date.valueOf(effectiveDate), Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<SiteUmkRow> listSiteUmk(long tenantId, long siteId) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, site_id, amount, effective_date FROM hrms.site_umk_history WHERE tenant_id = ? AND site_id = ? ORDER BY effective_date DESC",
                (rs, rowNum) -> new SiteUmkRow(
                        rs.getLong("id"),
                        rs.getLong("tenant_id"),
                        rs.getLong("site_id"),
                        rs.getBigDecimal("amount"),
                        rs.getDate("effective_date").toLocalDate()
                ),
                tenantId, siteId
        );
    }

    // --- Org Unit & Job Position ---

    public long insertOrgUnit(long tenantId, long companyId, Long parentUnitId, String unitCode, String name, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.org_unit (tenant_id, company_id, parent_unit_id, unit_code, name, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, parentUnitId, unitCode, name, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<OrgUnitRow> listOrgUnits(long tenantId, Long companyId, int limit, int offset) {
        if (companyId != null) {
            return jdbcTemplate.query(
                    "SELECT id, tenant_id, company_id, parent_unit_id, unit_code, name, is_active, version FROM hrms.org_unit WHERE tenant_id = ? AND company_id = ? ORDER BY id LIMIT ? OFFSET ?",
                    (rs, rowNum) -> new OrgUnitRow(rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"), (Long) rs.getObject("parent_unit_id"), rs.getString("unit_code"), rs.getString("name"), rs.getBoolean("is_active"), rs.getInt("version")),
                    tenantId, companyId, limit, offset
            );
        }
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, parent_unit_id, unit_code, name, is_active, version FROM hrms.org_unit WHERE tenant_id = ? ORDER BY id LIMIT ? OFFSET ?",
                (rs, rowNum) -> new OrgUnitRow(rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"), (Long) rs.getObject("parent_unit_id"), rs.getString("unit_code"), rs.getString("name"), rs.getBoolean("is_active"), rs.getInt("version")),
                tenantId, limit, offset
        );
    }

    public List<OrgUnitRow> listAllOrgUnitsByCompany(long tenantId, long companyId) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, parent_unit_id, unit_code, name, is_active, version FROM hrms.org_unit WHERE tenant_id = ? AND company_id = ? ORDER BY id ASC",
                (rs, rowNum) -> new OrgUnitRow(rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"), (Long) rs.getObject("parent_unit_id"), rs.getString("unit_code"), rs.getString("name"), rs.getBoolean("is_active"), rs.getInt("version")),
                tenantId, companyId
        );
    }

    public Optional<OrgUnitRow> findOrgUnitById(long tenantId, long id) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, parent_unit_id, unit_code, name, is_active, version FROM hrms.org_unit WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> new OrgUnitRow(rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"), (Long) rs.getObject("parent_unit_id"), rs.getString("unit_code"), rs.getString("name"), rs.getBoolean("is_active"), rs.getInt("version")),
                tenantId, id
        ).stream().findFirst();
    }

    public int updateOrgUnit(long tenantId, long id, Long parentUnitId, String name, int expectedVersion, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.org_unit SET parent_unit_id = ?, name = ?, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND version = ?",
                parentUnitId, name, Timestamp.from(now), actorId, tenantId, id, expectedVersion
        );
    }

    public int deactivateOrgUnit(long tenantId, long id, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.org_unit SET is_active = false, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND is_active = true",
                Timestamp.from(now), actorId, tenantId, id
        );
    }

    public long insertJobPosition(long tenantId, long companyId, String code, String name, String gradeCode, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.job_position (tenant_id, company_id, position_code, name, grade_code, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, code, name, gradeCode, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<JobPositionRow> listJobPositions(long tenantId, Long companyId, int limit, int offset) {
        if (companyId != null) {
            return jdbcTemplate.query(
                    "SELECT id, tenant_id, company_id, position_code, name, grade_code, is_active, version FROM hrms.job_position WHERE tenant_id = ? AND company_id = ? ORDER BY id LIMIT ? OFFSET ?",
                    (rs, rowNum) -> new JobPositionRow(rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"), rs.getString("position_code"), rs.getString("name"), rs.getString("grade_code"), rs.getBoolean("is_active"), rs.getInt("version")),
                    tenantId, companyId, limit, offset
            );
        }
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, position_code, name, grade_code, is_active, version FROM hrms.job_position WHERE tenant_id = ? ORDER BY id LIMIT ? OFFSET ?",
                (rs, rowNum) -> new JobPositionRow(rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"), rs.getString("position_code"), rs.getString("name"), rs.getString("grade_code"), rs.getBoolean("is_active"), rs.getInt("version")),
                tenantId, limit, offset
        );
    }

    public Optional<JobPositionRow> findJobPositionById(long tenantId, long id) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, position_code, name, grade_code, is_active, version FROM hrms.job_position WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> new JobPositionRow(rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"), rs.getString("position_code"), rs.getString("name"), rs.getString("grade_code"), rs.getBoolean("is_active"), rs.getInt("version")),
                tenantId, id
        ).stream().findFirst();
    }

    public int updateJobPosition(long tenantId, long id, String name, String gradeCode, int expectedVersion, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.job_position SET name = ?, grade_code = ?, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND version = ?",
                name, gradeCode, Timestamp.from(now), actorId, tenantId, id, expectedVersion
        );
    }

    public int deactivateJobPosition(long tenantId, long id, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.job_position SET is_active = false, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND is_active = true",
                Timestamp.from(now), actorId, tenantId, id
        );
    }

    // --- Module Toggle ---

    public void upsertModuleToggle(long tenantId, Long companyId, String moduleCode, boolean enabled, long actorId, Instant now) {
        jdbcTemplate.update(
                """
                INSERT INTO hrms.module_toggle (tenant_id, company_id, module_code, is_enabled, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, company_id, module_code)
                DO UPDATE SET is_enabled = EXCLUDED.is_enabled, updated_at = EXCLUDED.updated_at, updated_by = EXCLUDED.updated_by
                """,
                tenantId, companyId, moduleCode, enabled, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        );
    }

    public List<ModuleToggleRow> listModuleToggles(long tenantId, Long companyId) {
        if (companyId != null) {
            return jdbcTemplate.query(
                    "SELECT id, tenant_id, company_id, module_code, is_enabled FROM hrms.module_toggle WHERE tenant_id = ? AND (company_id IS NULL OR company_id = ?) ORDER BY module_code, company_id NULLS FIRST",
                    (rs, rowNum) -> new ModuleToggleRow(rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"), rs.getString("module_code"), rs.getBoolean("is_enabled")),
                    tenantId, companyId
            );
        }
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, module_code, is_enabled FROM hrms.module_toggle WHERE tenant_id = ? AND company_id IS NULL ORDER BY module_code",
                (rs, rowNum) -> new ModuleToggleRow(rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"), rs.getString("module_code"), rs.getBoolean("is_enabled")),
                tenantId
        );
    }

    // --- Holiday Calendar ---

    public long insertHoliday(long tenantId, Long companyId, Long siteId, LocalDate date, String type, String name, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.holiday_calendar (tenant_id, company_id, site_id, holiday_date, holiday_type, name, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, siteId, Date.valueOf(date), type, name, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public Optional<HolidayRow> findActiveHolidayById(long tenantId, long id) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, site_id, holiday_date, holiday_type, name FROM hrms.holiday_calendar WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL",
                (rs, rowNum) -> new HolidayRow(rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"), (Long) rs.getObject("site_id"), rs.getDate("holiday_date").toLocalDate(), rs.getString("holiday_type"), rs.getString("name")),
                tenantId, id
        ).stream().findFirst();
    }

    public List<HolidayRow> listActiveHolidays(long tenantId, int limit, int offset) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, site_id, holiday_date, holiday_type, name FROM hrms.holiday_calendar WHERE tenant_id = ? AND deleted_at IS NULL ORDER BY holiday_date ASC LIMIT ? OFFSET ?",
                (rs, rowNum) -> new HolidayRow(rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"), (Long) rs.getObject("site_id"), rs.getDate("holiday_date").toLocalDate(), rs.getString("holiday_type"), rs.getString("name")),
                tenantId, limit, offset
        );
    }

    public int softDeleteHoliday(long tenantId, long id, long actorId, String reason, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.holiday_calendar SET deleted_at = ?, deleted_by = ?, delete_reason = ?, updated_at = ?, updated_by = ? WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL",
                Timestamp.from(now), actorId, reason, Timestamp.from(now), actorId, tenantId, id
        );
    }

    // --- Pay Group ---

    public long insertPayGroup(
            long tenantId, long companyId, String code, String name, String frequency,
            int cutoffDay, int payDay, String holidayRule, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.pay_group (
                    tenant_id, company_id, pay_group_code, name, frequency,
                    attendance_cutoff_day, pay_day, holiday_pay_date_rule,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, code, name, frequency, cutoffDay, payDay, holidayRule,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<PayGroupRow> listPayGroups(long tenantId, String sortBy, String sortDir, int limit, int offset) {
        String orderCol = resolveSortColumn(PAY_GROUP_SORT, sortBy, "id");
        String dir = resolveSortDir(sortDir);
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, pay_group_code, name, frequency, attendance_cutoff_day, pay_day, holiday_pay_date_rule, is_active, version "
                        + "FROM hrms.pay_group WHERE tenant_id = ? ORDER BY " + orderCol + " " + dir + " LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapPayGroup(rs),
                tenantId, limit, offset
        );
    }

    public Optional<PayGroupRow> findPayGroupById(long tenantId, long id) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, pay_group_code, name, frequency, attendance_cutoff_day, pay_day, holiday_pay_date_rule, is_active, version "
                        + "FROM hrms.pay_group WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> mapPayGroup(rs),
                tenantId, id
        ).stream().findFirst();
    }

    public int updatePayGroup(
            long tenantId, long id, String name, String frequency, int cutoffDay, int payDay,
            String holidayRule, int expectedVersion, long actorId, Instant now
    ) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.pay_group
                SET name = ?, frequency = ?, attendance_cutoff_day = ?, pay_day = ?, holiday_pay_date_rule = ?,
                    updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ? AND version = ?
                """,
                name, frequency, cutoffDay, payDay, holidayRule, Timestamp.from(now), actorId, tenantId, id, expectedVersion
        );
    }

    public boolean isPayGroupReferenced(long tenantId, long payGroupId) {
        Boolean ref = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM hrms.employment WHERE tenant_id = ? AND pay_group_id = ?)",
                Boolean.class,
                tenantId, payGroupId
        );
        return Boolean.TRUE.equals(ref);
    }

    public int deactivatePayGroup(long tenantId, long id, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.pay_group SET is_active = false, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND is_active = true",
                Timestamp.from(now), actorId, tenantId, id
        );
    }

    // --- Policy Setting ---

    public long insertPolicySetting(
            long tenantId, Long companyId, Long siteId, Long payGroupId,
            String policyKey, String policyValueJson, LocalDate effectiveDate, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.policy_setting (
                    tenant_id, company_id, site_id, pay_group_id, policy_key, policy_value, effective_date,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, siteId, payGroupId, policyKey, policyValueJson, Date.valueOf(effectiveDate),
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public Optional<PolicySettingRow> findPolicyById(long tenantId, long id) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, site_id, pay_group_id, policy_key, policy_value::text AS policy_value, effective_date, version FROM hrms.policy_setting WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL",
                (rs, rowNum) -> mapPolicy(rs),
                tenantId, id
        ).stream().findFirst();
    }

    public int updatePolicySetting(long tenantId, long id, String policyValueJson, int expectedVersion, long actorId, Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.policy_setting
                SET policy_value = ?::jsonb, updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ? AND version = ? AND deleted_at IS NULL
                """,
                policyValueJson, Timestamp.from(now), actorId, tenantId, id, expectedVersion
        );
    }

    public Optional<PolicySettingRow> resolveEffectivePolicy(
            long tenantId, Long companyId, Long siteId, Long payGroupId, String policyKey, LocalDate asOfDate
    ) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, company_id, site_id, pay_group_id, policy_key, policy_value::text AS policy_value, effective_date, version
                FROM hrms.policy_setting
                WHERE tenant_id = ?
                  AND policy_key = ?
                  AND effective_date <= ?
                  AND deleted_at IS NULL
                  AND (pay_group_id IS NULL OR pay_group_id = ?)
                  AND (site_id IS NULL OR site_id = ?)
                  AND (company_id IS NULL OR company_id = ?)
                ORDER BY
                    CASE
                        WHEN pay_group_id IS NOT NULL THEN 4
                        WHEN site_id IS NOT NULL THEN 3
                        WHEN company_id IS NOT NULL THEN 2
                        ELSE 1
                    END DESC,
                    effective_date DESC,
                    id DESC
                LIMIT 1
                """,
                (rs, rowNum) -> mapPolicy(rs),
                tenantId, policyKey, Date.valueOf(asOfDate), payGroupId, siteId, companyId
        ).stream().findFirst();
    }

    // --- Disciplinary Level Policy, Exit Clearance Template, Announcement ---

    public long upsertDisciplinaryLevelPolicy(
            long tenantId, Long companyId, String levelCode, String levelName, int validityMonths,
            String promo, String salary, String mutation, String bonus, boolean requireOverride,
            long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.disciplinary_level_policy (
                    tenant_id, company_id, level_code, level_name, validity_months,
                    promotion_effect, salary_effect, mutation_effect, bonus_effect, require_override_approval,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, company_id, level_code)
                DO UPDATE SET level_name = EXCLUDED.level_name, validity_months = EXCLUDED.validity_months,
                              promotion_effect = EXCLUDED.promotion_effect, salary_effect = EXCLUDED.salary_effect,
                              mutation_effect = EXCLUDED.mutation_effect, bonus_effect = EXCLUDED.bonus_effect,
                              require_override_approval = EXCLUDED.require_override_approval,
                              updated_at = EXCLUDED.updated_at, updated_by = EXCLUDED.updated_by,
                              version = hrms.disciplinary_level_policy.version + 1
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, levelCode, levelName, validityMonths,
                promo, salary, mutation, bonus, requireOverride,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<DisciplinaryLevelPolicyRow> listDisciplinaryPolicies(long tenantId) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, level_code, level_name, validity_months, promotion_effect, salary_effect, mutation_effect, bonus_effect, require_override_approval, is_active, version FROM hrms.disciplinary_level_policy WHERE tenant_id = ? ORDER BY level_code",
                (rs, rowNum) -> new DisciplinaryLevelPolicyRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"),
                        rs.getString("level_code"), rs.getString("level_name"), rs.getInt("validity_months"),
                        rs.getString("promotion_effect"), rs.getString("salary_effect"),
                        rs.getString("mutation_effect"), rs.getString("bonus_effect"),
                        rs.getBoolean("require_override_approval"), rs.getBoolean("is_active"), rs.getInt("version")
                ),
                tenantId
        );
    }

    public long insertExitClearanceTemplate(
            long tenantId, Long companyId, String unitCode, String itemName, String ownerRole,
            boolean mandatory, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.exit_clearance_template (
                    tenant_id, company_id, unit_code, item_name, owner_role, is_mandatory,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, unitCode, itemName, ownerRole, mandatory,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<ExitClearanceTemplateRow> listExitClearanceTemplates(long tenantId) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, unit_code, item_name, owner_role, is_mandatory, is_active, version FROM hrms.exit_clearance_template WHERE tenant_id = ? ORDER BY unit_code, item_name",
                (rs, rowNum) -> new ExitClearanceTemplateRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"),
                        rs.getString("unit_code"), rs.getString("item_name"), rs.getString("owner_role"),
                        rs.getBoolean("is_mandatory"), rs.getBoolean("is_active"), rs.getInt("version")
                ),
                tenantId
        );
    }

    public long insertAnnouncement(
            long tenantId, Long companyId, Long targetSiteId, Long targetUnitId,
            String title, String body, Instant publishedAt, Instant expiresAt, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.announcement (
                    tenant_id, company_id, target_site_id, target_unit_id, title, body, published_at, expires_at,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, targetSiteId, targetUnitId, title, body,
                publishedAt != null ? Timestamp.from(publishedAt) : null,
                expiresAt != null ? Timestamp.from(expiresAt) : null,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<AnnouncementRow> listAnnouncements(long tenantId, int limit, int offset) {
        return jdbcTemplate.query(
                "SELECT id, tenant_id, company_id, target_site_id, target_unit_id, title, body, published_at, expires_at, is_active, version FROM hrms.announcement WHERE tenant_id = ? ORDER BY published_at DESC NULLS LAST, id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> new AnnouncementRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"),
                        (Long) rs.getObject("target_site_id"), (Long) rs.getObject("target_unit_id"),
                        rs.getString("title"), rs.getString("body"),
                        rs.getTimestamp("published_at") != null ? rs.getTimestamp("published_at").toInstant() : null,
                        rs.getTimestamp("expires_at") != null ? rs.getTimestamp("expires_at").toInstant() : null,
                        rs.getBoolean("is_active"), rs.getInt("version")
                ),
                tenantId, limit, offset
        );
    }

    // --- Helpers & Mappers ---

    private static String resolveSortColumn(Map<String, String> whitelist, String sortBy, String defaultCol) {
        if (sortBy == null || sortBy.isBlank()) {
            return defaultCol;
        }
        String mapped = whitelist.get(sortBy.trim());
        if (mapped == null) {
            throw new IllegalArgumentException("Parameter sort tidak valid: " + sortBy);
        }
        return mapped;
    }

    private static String resolveSortDir(String sortDir) {
        if (sortDir == null || sortDir.isBlank()) {
            return "ASC";
        }
        String upper = sortDir.trim().toUpperCase();
        if (!"ASC".equals(upper) && !"DESC".equals(upper)) {
            throw new IllegalArgumentException("Arah sort tidak valid.");
        }
        return upper;
    }

    private static CompanyRow mapCompany(ResultSet rs) throws SQLException {
        return new CompanyRow(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getString("company_code"),
                rs.getString("name"), rs.getString("company_type"), rs.getBoolean("is_active"), rs.getInt("version")
        );
    }

    private static TaxOfficeRow mapTaxOffice(ResultSet rs) throws SQLException {
        return new TaxOfficeRow(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"),
                rs.getString("tax_office_code"), rs.getString("kpp_code"), rs.getString("kpp_name"),
                rs.getString("npwp_branch"), rs.getString("nitku"), rs.getBoolean("is_active"), rs.getInt("version")
        );
    }

    private static SiteRow mapSite(ResultSet rs) throws SQLException {
        return new SiteRow(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"),
                (Long) rs.getObject("tax_office_id"), rs.getString("site_code"), rs.getString("name"),
                rs.getString("city"), rs.getString("address"), rs.getString("timezone"),
                rs.getBoolean("is_head_office"), rs.getBoolean("is_active"), rs.getInt("version")
        );
    }

    private static PayGroupRow mapPayGroup(ResultSet rs) throws SQLException {
        return new PayGroupRow(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("company_id"),
                rs.getString("pay_group_code"), rs.getString("name"), rs.getString("frequency"),
                rs.getInt("attendance_cutoff_day"), rs.getInt("pay_day"), rs.getString("holiday_pay_date_rule"),
                rs.getBoolean("is_active"), rs.getInt("version")
        );
    }

    private static PolicySettingRow mapPolicy(ResultSet rs) throws SQLException {
        return new PolicySettingRow(
                rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"),
                (Long) rs.getObject("site_id"), (Long) rs.getObject("pay_group_id"),
                rs.getString("policy_key"), rs.getString("policy_value"),
                rs.getDate("effective_date").toLocalDate(), rs.getInt("version")
        );
    }

    public record UserUiInfo(
            long userId,
            Long personId,
            String username,
            String fullName,
            String email,
            boolean mfaEnabled,
            boolean hasProfilePhoto
    ) {}

    public UserUiInfo findUserUiInfo(long tenantId, long userId) {
        return jdbcTemplate.queryForObject("""
                SELECT ua.id AS user_id,
                       ua.person_id,
                       ua.username,
                       COALESCE(p.full_name, ua.username) AS full_name,
                       ua.email,
                       ua.mfa_enabled,
                       EXISTS (
                           SELECT 1 FROM hrms.person_document pd
                           WHERE pd.tenant_id = ua.tenant_id
                             AND pd.person_id = ua.person_id
                             AND pd.doc_category = 'PROFILE_PHOTO'
                             AND pd.deleted_at IS NULL
                       ) AS has_profile_photo
                FROM hrms.user_account ua
                LEFT JOIN hrms.person p ON p.id = ua.person_id AND p.tenant_id = ua.tenant_id
                WHERE ua.tenant_id = ? AND ua.id = ?
                """, (rs, i) -> new UserUiInfo(
                rs.getLong("user_id"),
                rs.getObject("person_id", Long.class),
                rs.getString("username"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getBoolean("mfa_enabled"),
                rs.getBoolean("has_profile_photo")
        ), tenantId, userId);
    }

    public List<hris.hrms.masterpolicy.dto.MasterPolicyDtos.CompanySummary> findAllowedCompaniesForUser(long tenantId, long userId) {
        Boolean hasTenantScope = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM hrms.role_assignment
                    WHERE tenant_id = ? AND user_account_id = ? AND is_active = true AND scope_type = 'TENANT'
                )
                """, Boolean.class, tenantId, userId);
        if (Boolean.TRUE.equals(hasTenantScope)) {
            return jdbcTemplate.query("""
                    SELECT id, company_code, name
                    FROM hrms.company
                    WHERE tenant_id = ? AND is_active = true
                    ORDER BY id ASC
                    """, (rs, i) -> new hris.hrms.masterpolicy.dto.MasterPolicyDtos.CompanySummary(
                    rs.getLong("id"), rs.getString("company_code"), rs.getString("name")
            ), tenantId);
        }

        List<hris.hrms.masterpolicy.dto.MasterPolicyDtos.CompanySummary> scoped = jdbcTemplate.query("""
                SELECT DISTINCT c.id, c.company_code, c.name
                FROM (
                    SELECT ra.scope_company_id AS company_id
                    FROM hrms.role_assignment ra
                    WHERE ra.tenant_id = ? AND ra.user_account_id = ? AND ra.is_active = true
                      AND ra.scope_company_id IS NOT NULL
                    UNION
                    SELECT eac.company_id
                    FROM hrms.user_account ua
                    JOIN hrms.employment e ON e.person_id = ua.person_id AND e.tenant_id = ua.tenant_id AND e.employment_status IN ('ACTIVE', 'BENCH')
                    JOIN hrms.employment_allowed_company eac ON eac.employment_id = e.id AND eac.tenant_id = e.tenant_id
                    WHERE ua.tenant_id = ? AND ua.id = ?
                      AND eac.is_active = true
                      AND eac.valid_from <= CURRENT_DATE
                      AND (eac.valid_to IS NULL OR eac.valid_to >= CURRENT_DATE)
                ) allowed
                JOIN hrms.company c ON c.id = allowed.company_id AND c.tenant_id = ?
                WHERE c.is_active = true
                ORDER BY c.id ASC
                """, (rs, i) -> new hris.hrms.masterpolicy.dto.MasterPolicyDtos.CompanySummary(
                rs.getLong("id"), rs.getString("company_code"), rs.getString("name")
        ), tenantId, userId, tenantId, userId, tenantId);
        if (!scoped.isEmpty()) {
            return scoped;
        }

        // OWN / DIRECT_REPORTS fallback: company utama + employment_allowed_company aktif milik user
        return jdbcTemplate.query("""
                SELECT DISTINCT c.id, c.company_code, c.name
                FROM (
                    SELECT e.employer_company_id AS company_id
                    FROM hrms.user_account ua
                    JOIN hrms.employment e ON e.person_id = ua.person_id AND e.tenant_id = ua.tenant_id AND e.employment_status IN ('ACTIVE', 'BENCH')
                    WHERE ua.tenant_id = ? AND ua.id = ?
                    UNION
                    SELECT eac.company_id
                    FROM hrms.user_account ua
                    JOIN hrms.employment e ON e.person_id = ua.person_id AND e.tenant_id = ua.tenant_id AND e.employment_status IN ('ACTIVE', 'BENCH')
                    JOIN hrms.employment_allowed_company eac ON eac.employment_id = e.id AND eac.tenant_id = e.tenant_id
                    WHERE ua.tenant_id = ? AND ua.id = ?
                      AND eac.is_active = true
                      AND eac.valid_from <= CURRENT_DATE
                      AND (eac.valid_to IS NULL OR eac.valid_to >= CURRENT_DATE)
                ) allowed
                JOIN hrms.company c ON c.id = allowed.company_id AND c.tenant_id = ?
                WHERE c.is_active = true
                ORDER BY c.id ASC
                """, (rs, i) -> new hris.hrms.masterpolicy.dto.MasterPolicyDtos.CompanySummary(
                rs.getLong("id"), rs.getString("company_code"), rs.getString("name")
        ), tenantId, userId, tenantId, userId, tenantId);
    }
}
