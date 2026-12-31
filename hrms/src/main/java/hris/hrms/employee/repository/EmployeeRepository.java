package hris.hrms.employee.repository;

import hris.hrms.employee.domain.EmployeeModels.*;
import hris.hrms.employee.dto.EmployeeDtos.ClientSupervisorEmployeeItem;
import hris.hrms.employee.dto.EmployeeDtos.EmployeeGridItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Repositori 3 lapis data karyawan ({@code person}, {@code employment}, {@code assignment},
 * {@code employment_bank_account}, {@code person_document}) dengan RLS aktif.
 */
@Repository
public class EmployeeRepository {

    private static final Map<String, String> EMP_SORT = Map.of(
            "id", "e.id",
            "employeeCode", "e.employee_code",
            "fullName", "p.full_name",
            "joinDate", "e.join_date"
    );

    private final JdbcTemplate jdbcTemplate;

    public EmployeeRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public Optional<PersonRow> findPersonById(long tenantId, long personId) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, full_name, birth_date, gender, personal_email, phone, address,
                       nik_value, nik_key_version, nik_blind_index, npwp_value, npwp_key_version,
                       no_kk, bpjs_kes_no, bpjs_tk_no, version
                FROM hrms.person WHERE tenant_id = ? AND id = ?
                """,
                (rs, rowNum) -> mapPerson(rs),
                tenantId, personId
        ).stream().findFirst();
    }

    public Optional<PersonRow> findPersonByNikBlindIndexes(long tenantId, List<String> blindIndexes) {
        if (blindIndexes == null || blindIndexes.isEmpty()) {
            return Optional.empty();
        }
        String placeholders = String.join(",", Collections.nCopies(blindIndexes.size(), "?"));
        Object[] args = new Object[1 + blindIndexes.size()];
        args[0] = tenantId;
        for (int i = 0; i < blindIndexes.size(); i++) {
            args[1 + i] = blindIndexes.get(i);
        }
        return jdbcTemplate.query(
                "SELECT id, tenant_id, full_name, birth_date, gender, personal_email, phone, address, "
                        + "nik_value, nik_key_version, nik_blind_index, npwp_value, npwp_key_version, "
                        + "no_kk, bpjs_kes_no, bpjs_tk_no, version "
                        + "FROM hrms.person WHERE tenant_id = ? AND nik_blind_index IN (" + placeholders + ") LIMIT 1",
                (rs, rowNum) -> mapPerson(rs),
                args
        ).stream().findFirst();
    }

    public long insertPerson(
            long tenantId, String fullName, LocalDate birthDate, String gender,
            String personalEmail, String phone, String address,
            String nikValue, String nikKeyVersion, String nikBlindIndex, String nikBlindVersion,
            String npwpValue, String npwpKeyVersion, String npwpBlindIndex, String npwpBlindVersion,
            String noKk, String bpjsKesNo, String bpjsTkNo, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.person (
                    tenant_id, full_name, birth_date, gender, personal_email, phone, address,
                    nik_value, nik_key_version, nik_blind_index, nik_blind_index_key_version,
                    npwp_value, npwp_key_version, npwp_blind_index, npwp_blind_index_key_version,
                    no_kk, bpjs_kes_no, bpjs_tk_no, created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, fullName, birthDate != null ? Date.valueOf(birthDate) : null, gender,
                personalEmail, phone, address,
                nikValue, nikKeyVersion, nikBlindIndex, nikBlindVersion,
                npwpValue, npwpKeyVersion, npwpBlindIndex, npwpBlindVersion,
                noKk, bpjsKesNo, bpjsTkNo, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public long insertEmployment(
            long tenantId, long personId, long employerCompanyId, String employeeCode,
            String employmentType, LocalDate joinDate, LocalDate endDate,
            long payGroupId, String taxCategory, String taxMethod, String ptkpStatus,
            long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.employment (
                    tenant_id, person_id, employer_company_id, employee_code, employment_type,
                    employment_status, join_date, end_date, pay_group_id, tax_category, tax_method, ptkp_status,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, personId, employerCompanyId, employeeCode, employmentType,
                Date.valueOf(joinDate), endDate != null ? Date.valueOf(endDate) : null,
                payGroupId, taxCategory, taxMethod, ptkpStatus,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public Optional<EmploymentRow> findEmploymentById(long tenantId, long employmentId) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, person_id, employer_company_id, employee_code, employment_type,
                       employment_status, join_date, end_date, pay_group_id, tax_category, tax_method, ptkp_status, version
                FROM hrms.employment WHERE tenant_id = ? AND id = ?
                """,
                (rs, rowNum) -> mapEmployment(rs),
                tenantId, employmentId
        ).stream().findFirst();
    }

    public int updateEmploymentTax(
            long tenantId, long employmentId, long payGroupId, String taxCategory,
            String taxMethod, String ptkpStatus, int expectedVersion, long actorId, Instant now
    ) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.employment
                SET pay_group_id = ?, tax_category = ?, tax_method = ?, ptkp_status = ?,
                    updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ? AND version = ?
                """,
                payGroupId, taxCategory, taxMethod, ptkpStatus,
                Timestamp.from(now), actorId, tenantId, employmentId, expectedVersion
        );
    }

    public int updateEmploymentStatus(
            long tenantId, long employmentId, String status, LocalDate endDate, long actorId, Instant now
    ) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.employment
                SET employment_status = ?, end_date = COALESCE(?, end_date), updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ?
                """,
                status, endDate != null ? Date.valueOf(endDate) : null, Timestamp.from(now), actorId, tenantId, employmentId
        );
    }

    public int countActiveEmploymentsForPerson(long tenantId, long personId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM hrms.employment WHERE tenant_id = ? AND person_id = ? AND employment_status IN ('ACTIVE', 'BENCH')",
                Integer.class,
                tenantId, personId
        );
        return count != null ? count : 0;
    }

    public Optional<Long> findUserAccountIdByPersonId(long tenantId, long personId) {
        return jdbcTemplate.query(
                "SELECT id FROM hrms.user_account WHERE tenant_id = ? AND person_id = ? LIMIT 1",
                (rs, rowNum) -> rs.getLong("id"),
                tenantId, personId
        ).stream().findFirst();
    }

    public void updateUserAccountStatusByPerson(long tenantId, long personId, String status, long actorId, Instant now) {
        jdbcTemplate.update(
                "UPDATE hrms.user_account SET status = ?, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND person_id = ?",
                status, Timestamp.from(now), actorId, tenantId, personId
        );
    }

    public long insertBankAccount(
            long tenantId, long employmentId, String bankCode, String holderName,
            String accValue, String accKeyVersion, String accBlindIndex, String accBlindVersion,
            boolean primary, long actorId, Instant now
    ) {
        if (primary) {
            jdbcTemplate.update(
                    "UPDATE hrms.employment_bank_account SET is_primary = false WHERE tenant_id = ? AND employment_id = ? AND is_primary = true",
                    tenantId, employmentId
            );
        }
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.employment_bank_account (
                    tenant_id, employment_id, bank_code, account_holder_name,
                    account_number_value, account_number_key_version,
                    account_number_blind_index, account_number_blind_index_key_version,
                    is_primary, created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, bankCode, holderName,
                accValue, accKeyVersion, accBlindIndex, accBlindVersion,
                primary, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<BankAccountRow> listBankAccountsByEmployment(long tenantId, long employmentId) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, employment_id, bank_code, account_holder_name,
                       account_number_value, account_number_key_version, is_primary, is_active, version
                FROM hrms.employment_bank_account
                WHERE tenant_id = ? AND employment_id = ? AND is_active = true
                ORDER BY is_primary DESC, id ASC
                """,
                (rs, rowNum) -> new BankAccountRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                        rs.getString("bank_code"), rs.getString("account_holder_name"),
                        rs.getString("account_number_value"), rs.getString("account_number_key_version"),
                        rs.getBoolean("is_primary"), rs.getBoolean("is_active"), rs.getInt("version")
                ),
                tenantId, employmentId
        );
    }

    public long insertAssignment(
            long tenantId, long employmentId, Long workCompanyId, Long siteId, Long unitId,
            Long positionId, Long managerUserAccountId, String status,
            LocalDate validFrom, LocalDate validTo, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.assignment (
                    tenant_id, employment_id, work_company_id, site_id, unit_id, position_id,
                    manager_user_account_id, is_primary, status, valid_from, valid_to,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, true, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, workCompanyId, siteId, unitId, positionId,
                managerUserAccountId, status, Date.valueOf(validFrom),
                validTo != null ? Date.valueOf(validTo) : null,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public Optional<AssignmentRow> findActivePrimaryAssignment(long tenantId, long employmentId) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, employment_id, work_company_id, site_id, unit_id, position_id,
                       manager_user_account_id, is_primary, status, valid_from, valid_to, version
                FROM hrms.assignment
                WHERE tenant_id = ? AND employment_id = ? AND is_primary = true AND status IN ('ACTIVE', 'BENCH')
                ORDER BY valid_from DESC LIMIT 1
                """,
                (rs, rowNum) -> new AssignmentRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                        (Long) rs.getObject("work_company_id"), (Long) rs.getObject("site_id"),
                        (Long) rs.getObject("unit_id"), (Long) rs.getObject("position_id"),
                        (Long) rs.getObject("manager_user_account_id"),
                        rs.getBoolean("is_primary"), rs.getString("status"),
                        rs.getDate("valid_from").toLocalDate(),
                        rs.getDate("valid_to") != null ? rs.getDate("valid_to").toLocalDate() : null,
                        rs.getInt("version")
                ),
                tenantId, employmentId
        ).stream().findFirst();
    }

    public void endActiveAssignments(long tenantId, long employmentId, LocalDate endDate, long actorId, Instant now) {
        jdbcTemplate.update(
                """
                UPDATE hrms.assignment
                SET status = 'ENDED', valid_to = COALESCE(valid_to, ?), updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND employment_id = ? AND status IN ('ACTIVE', 'BENCH')
                """,
                Date.valueOf(endDate), Timestamp.from(now), actorId, tenantId, employmentId
        );
    }

    public List<EmployeeGridRaw> listEmployees(long tenantId, Long employerCompanyId, String sortBy, String sortDir, int limit, int offset) {
        String orderCol = EMP_SORT.getOrDefault(sortBy != null ? sortBy.trim() : "id", "e.id");
        if (sortBy != null && !sortBy.isBlank() && !EMP_SORT.containsKey(sortBy.trim())) {
            throw new IllegalArgumentException("Parameter sort tidak valid: " + sortBy);
        }
        String dir = "DESC".equalsIgnoreCase(sortDir) ? "DESC" : "ASC";

        String sql = """
                SELECT e.id AS employment_id, e.person_id, e.employer_company_id, e.employee_code,
                       p.full_name, e.employment_status, p.nik_value, p.nik_key_version,
                       a.work_company_id, a.site_id,
                       EXISTS(SELECT 1 FROM hrms.user_account ua WHERE ua.tenant_id = e.tenant_id AND ua.person_id = e.person_id) AS has_user
                FROM hrms.employment e
                JOIN hrms.person p ON p.tenant_id = e.tenant_id AND p.id = e.person_id
                LEFT JOIN hrms.assignment a ON a.tenant_id = e.tenant_id AND a.employment_id = e.id AND a.is_primary = true AND a.status IN ('ACTIVE', 'BENCH')
                WHERE e.tenant_id = ?
                """ + (employerCompanyId != null ? " AND e.employer_company_id = ? " : "")
                + " ORDER BY " + orderCol + " " + dir + " LIMIT ? OFFSET ?";

        if (employerCompanyId != null) {
            return jdbcTemplate.query(sql, (rs, rowNum) -> mapGridRaw(rs), tenantId, employerCompanyId, limit, offset);
        }
        return jdbcTemplate.query(sql, (rs, rowNum) -> mapGridRaw(rs), tenantId, limit, offset);
    }

    public Optional<SupervisorScope> findClientSupervisorScope(long tenantId, long userId) {
        return jdbcTemplate.query(
                """
                SELECT scope_company_id, scope_site_id
                FROM hrms.role_assignment
                WHERE tenant_id = ? AND user_account_id = ? AND role_code = 'CLIENT_SUPERVISOR' AND is_active = true
                LIMIT 1
                """,
                (rs, rowNum) -> new SupervisorScope(
                        (Long) rs.getObject("scope_company_id"),
                        (Long) rs.getObject("scope_site_id")
                ),
                tenantId, userId
        ).stream().findFirst();
    }

    public List<ClientSupervisorEmployeeItem> listForClientSupervisor(long tenantId, long workCompanyId, Long siteId, int limit, int offset) {
        return jdbcTemplate.query(
                """
                SELECT e.id AS employment_id, e.employee_code, p.full_name,
                       a.site_id, a.unit_id, a.position_id, a.status AS assignment_status
                FROM hrms.assignment a
                JOIN hrms.employment e ON e.tenant_id = a.tenant_id AND e.id = a.employment_id
                JOIN hrms.person p ON p.tenant_id = e.tenant_id AND p.id = e.person_id
                WHERE a.tenant_id = ?
                  AND a.work_company_id = ?
                  AND (? IS NULL OR a.site_id = ?)
                  AND a.is_primary = true
                  AND a.status = 'ACTIVE'
                ORDER BY e.employee_code ASC
                LIMIT ? OFFSET ?
                """,
                (rs, rowNum) -> new ClientSupervisorEmployeeItem(
                        rs.getLong("employment_id"),
                        rs.getString("employee_code"),
                        rs.getString("full_name"),
                        (Long) rs.getObject("site_id"),
                        (Long) rs.getObject("unit_id"),
                        (Long) rs.getObject("position_id"),
                        rs.getString("assignment_status")
                ),
                tenantId, workCompanyId, siteId, siteId, limit, offset
        );
    }

    // --- Documents ---

    public long insertDocument(
            long tenantId, long personId, Long employmentId, String docCategory, String storageKey,
            String originalFilename, String mimeType, long sizeBytes, String scanStatus, boolean temporary,
            long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.person_document (
                    tenant_id, person_id, employment_id, doc_category, storage_key,
                    original_filename, mime_type, size_bytes, scan_status, is_temporary,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, personId, employmentId, docCategory, storageKey,
                originalFilename, mimeType, sizeBytes, scanStatus, temporary,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public Optional<PersonDocumentRow> findDocumentById(long tenantId, long documentId) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, person_id, employment_id, doc_category, storage_key,
                       original_filename, mime_type, size_bytes, scan_status, is_temporary, created_at
                FROM hrms.person_document
                WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL
                """,
                (rs, rowNum) -> new PersonDocumentRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("person_id"),
                        (Long) rs.getObject("employment_id"), rs.getString("doc_category"),
                        rs.getString("storage_key"), rs.getString("original_filename"),
                        rs.getString("mime_type"), rs.getLong("size_bytes"),
                        rs.getString("scan_status"), rs.getBoolean("is_temporary"),
                        rs.getTimestamp("created_at").toInstant()
                ),
                tenantId, documentId
        ).stream().findFirst();
    }

    public List<PersonDocumentRow> listDocumentsByPerson(long tenantId, long personId) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, person_id, employment_id, doc_category, storage_key,
                       original_filename, mime_type, size_bytes, scan_status, is_temporary, created_at
                FROM hrms.person_document
                WHERE tenant_id = ? AND person_id = ? AND deleted_at IS NULL
                ORDER BY created_at DESC
                """,
                (rs, rowNum) -> new PersonDocumentRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("person_id"),
                        (Long) rs.getObject("employment_id"), rs.getString("doc_category"),
                        rs.getString("storage_key"), rs.getString("original_filename"),
                        rs.getString("mime_type"), rs.getLong("size_bytes"),
                        rs.getString("scan_status"), rs.getBoolean("is_temporary"),
                        rs.getTimestamp("created_at").toInstant()
                ),
                tenantId, personId
        );
    }

    public int softDeleteDocument(long tenantId, long documentId, long actorId, String reason, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.person_document SET deleted_at = ?, deleted_by = ?, delete_reason = ?, updated_at = ?, updated_by = ? WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL",
                Timestamp.from(now), actorId, reason, Timestamp.from(now), actorId, tenantId, documentId
        );
    }

    // --- Allowed Site & Allowed Company (V8) ---

    public Optional<Long> findActiveSiteCompanyId(long tenantId, long siteId) {
        return jdbcTemplate.query(
                """
                SELECT s.company_id
                FROM hrms.site s
                JOIN hrms.company c ON c.id = s.company_id AND c.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.id = ? AND s.is_active = true AND c.is_active = true
                """,
                (rs, rowNum) -> rs.getLong("company_id"),
                tenantId, siteId
        ).stream().findFirst();
    }

    public boolean isActiveCompanyInTenant(long tenantId, long companyId) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM hrms.company WHERE tenant_id = ? AND id = ? AND is_active = true)",
                Boolean.class, tenantId, companyId
        );
        return Boolean.TRUE.equals(exists);
    }

    public List<hris.hrms.employee.dto.EmployeeDtos.AllowedSiteRow> listAllowedSites(long tenantId, long employmentId) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, employment_id, site_id, valid_from, valid_to, is_active
                FROM hrms.employment_allowed_site
                WHERE tenant_id = ? AND employment_id = ?
                ORDER BY is_active DESC, valid_from DESC, id DESC
                """,
                (rs, rowNum) -> new hris.hrms.employee.dto.EmployeeDtos.AllowedSiteRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                        rs.getLong("site_id"), rs.getDate("valid_from").toLocalDate(),
                        rs.getDate("valid_to") != null ? rs.getDate("valid_to").toLocalDate() : null,
                        rs.getBoolean("is_active")
                ),
                tenantId, employmentId
        );
    }

    public Optional<hris.hrms.employee.dto.EmployeeDtos.AllowedSiteRow> findAllowedSiteById(long tenantId, long employmentId, long id) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, employment_id, site_id, valid_from, valid_to, is_active
                FROM hrms.employment_allowed_site
                WHERE tenant_id = ? AND employment_id = ? AND id = ?
                """,
                (rs, rowNum) -> new hris.hrms.employee.dto.EmployeeDtos.AllowedSiteRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                        rs.getLong("site_id"), rs.getDate("valid_from").toLocalDate(),
                        rs.getDate("valid_to") != null ? rs.getDate("valid_to").toLocalDate() : null,
                        rs.getBoolean("is_active")
                ),
                tenantId, employmentId, id
        ).stream().findFirst();
    }

    public long insertAllowedSite(long tenantId, long employmentId, long siteId, LocalDate validFrom, LocalDate validTo, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.employment_allowed_site
                    (tenant_id, employment_id, site_id, valid_from, valid_to, is_active, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, true, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, siteId, Date.valueOf(validFrom),
                validTo != null ? Date.valueOf(validTo) : null,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public int deactivateAllowedSite(long tenantId, long employmentId, long id, long actorId, Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.employment_allowed_site
                SET is_active = false, updated_at = ?, updated_by = ?
                WHERE tenant_id = ? AND employment_id = ? AND id = ? AND is_active = true
                """,
                Timestamp.from(now), actorId, tenantId, employmentId, id
        );
    }

    public List<hris.hrms.employee.dto.EmployeeDtos.AllowedCompanyRow> listAllowedCompanies(long tenantId, long employmentId) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, employment_id, company_id, valid_from, valid_to, is_active
                FROM hrms.employment_allowed_company
                WHERE tenant_id = ? AND employment_id = ?
                ORDER BY is_active DESC, valid_from DESC, id DESC
                """,
                (rs, rowNum) -> new hris.hrms.employee.dto.EmployeeDtos.AllowedCompanyRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                        rs.getLong("company_id"), rs.getDate("valid_from").toLocalDate(),
                        rs.getDate("valid_to") != null ? rs.getDate("valid_to").toLocalDate() : null,
                        rs.getBoolean("is_active")
                ),
                tenantId, employmentId
        );
    }

    public Optional<hris.hrms.employee.dto.EmployeeDtos.AllowedCompanyRow> findAllowedCompanyById(long tenantId, long employmentId, long id) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, employment_id, company_id, valid_from, valid_to, is_active
                FROM hrms.employment_allowed_company
                WHERE tenant_id = ? AND employment_id = ? AND id = ?
                """,
                (rs, rowNum) -> new hris.hrms.employee.dto.EmployeeDtos.AllowedCompanyRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                        rs.getLong("company_id"), rs.getDate("valid_from").toLocalDate(),
                        rs.getDate("valid_to") != null ? rs.getDate("valid_to").toLocalDate() : null,
                        rs.getBoolean("is_active")
                ),
                tenantId, employmentId, id
        ).stream().findFirst();
    }

    public long insertAllowedCompany(long tenantId, long employmentId, long companyId, LocalDate validFrom, LocalDate validTo, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.employment_allowed_company
                    (tenant_id, employment_id, company_id, valid_from, valid_to, is_active, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, true, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, companyId, Date.valueOf(validFrom),
                validTo != null ? Date.valueOf(validTo) : null,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public int deactivateAllowedCompany(long tenantId, long employmentId, long id, long actorId, Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.employment_allowed_company
                SET is_active = false, updated_at = ?, updated_by = ?
                WHERE tenant_id = ? AND employment_id = ? AND id = ? AND is_active = true
                """,
                Timestamp.from(now), actorId, tenantId, employmentId, id
        );
    }

    public boolean isSiteAllowedForAttendance(long tenantId, long employmentId, long siteId, LocalDate date) {
        Boolean allowed = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1 FROM hrms.assignment a
                    WHERE a.tenant_id = ? AND a.employment_id = ? AND a.site_id = ?
                      AND a.status IN ('ACTIVE', 'BENCH')
                      AND a.valid_from <= ? AND (a.valid_to IS NULL OR a.valid_to >= ?)
                    UNION ALL
                    SELECT 1 FROM hrms.employment_allowed_site eas
                    JOIN hrms.site s ON s.id = eas.site_id AND s.tenant_id = eas.tenant_id
                    WHERE eas.tenant_id = ? AND eas.employment_id = ? AND eas.site_id = ?
                      AND eas.is_active = true AND s.is_active = true
                      AND eas.valid_from <= ? AND (eas.valid_to IS NULL OR eas.valid_to >= ?)
                )
                """,
                Boolean.class,
                tenantId, employmentId, siteId, Date.valueOf(date), Date.valueOf(date),
                tenantId, employmentId, siteId, Date.valueOf(date), Date.valueOf(date)
        );
        return Boolean.TRUE.equals(allowed);
    }

    public record EmployeeGridRaw(
            long employmentId, long personId, long employerCompanyId, String employeeCode,
            String fullName, String employmentStatus, String nikValue, String nikKeyVersion,
            Long workCompanyId, Long siteId, boolean hasUserAccount
    ) {}

    private static EmployeeGridRaw mapGridRaw(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new EmployeeGridRaw(
                rs.getLong("employment_id"), rs.getLong("person_id"), rs.getLong("employer_company_id"),
                rs.getString("employee_code"), rs.getString("full_name"), rs.getString("employment_status"),
                rs.getString("nik_value"), rs.getString("nik_key_version"),
                (Long) rs.getObject("work_company_id"), (Long) rs.getObject("site_id"),
                rs.getBoolean("has_user")
        );
    }

    private static PersonRow mapPerson(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new PersonRow(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getString("full_name"),
                rs.getDate("birth_date") != null ? rs.getDate("birth_date").toLocalDate() : null,
                rs.getString("gender"), rs.getString("personal_email"), rs.getString("phone"), rs.getString("address"),
                rs.getString("nik_value"), rs.getString("nik_key_version"), rs.getString("nik_blind_index"),
                rs.getString("npwp_value"), rs.getString("npwp_key_version"),
                rs.getString("no_kk"), rs.getString("bpjs_kes_no"), rs.getString("bpjs_tk_no"),
                rs.getInt("version")
        );
    }

    private static EmploymentRow mapEmployment(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new EmploymentRow(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("person_id"),
                rs.getLong("employer_company_id"), rs.getString("employee_code"),
                rs.getString("employment_type"), rs.getString("employment_status"),
                rs.getDate("join_date").toLocalDate(),
                rs.getDate("end_date") != null ? rs.getDate("end_date").toLocalDate() : null,
                rs.getLong("pay_group_id"), rs.getString("tax_category"),
                rs.getString("tax_method"), rs.getString("ptkp_status"), rs.getInt("version")
        );
    }
}
