package hris.hrms.exitclearance.repository;

import hris.hrms.exitclearance.domain.ExitClearanceModels.ExitCaseRow;
import hris.hrms.exitclearance.domain.ExitClearanceModels.ExitClearanceItemRow;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public class ExitClearanceRepository {

    private final JdbcTemplate jdbcTemplate;

    public ExitClearanceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record TemplateSnapshot(long id, String unitCode, String itemName, String ownerRole, boolean isMandatory) {
    }

    private static final RowMapper<ExitCaseRow> CASE_MAPPER = (rs, i) -> {
        Date resignDate = rs.getDate("resign_submitted_date");
        Timestamp revokedAt = rs.getTimestamp("access_revoked_at");
        Timestamp closedAt = rs.getTimestamp("closed_at");
        Timestamp cancelledAt = rs.getTimestamp("cancelled_at");
        return new ExitCaseRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("company_id"),
                rs.getLong("employment_id"),
                rs.getString("employee_code"),
                rs.getString("employee_name"),
                rs.getString("exit_type"),
                resignDate != null ? resignDate.toLocalDate() : null,
                rs.getDate("last_working_day").toLocalDate(),
                rs.getString("reason"),
                rs.getString("personal_email"),
                rs.getBoolean("personal_email_verified"),
                rs.getObject("exit_doc_id", Long.class),
                rs.getString("status"),
                rs.getBoolean("has_negative_leave_balance"),
                rs.getBigDecimal("negative_leave_days"),
                rs.getString("override_reason"),
                rs.getObject("override_by", Long.class),
                revokedAt != null ? revokedAt.toInstant() : null,
                closedAt != null ? closedAt.toInstant() : null,
                cancelledAt != null ? cancelledAt.toInstant() : null,
                rs.getString("cancel_reason"),
                rs.getTimestamp("created_at").toInstant()
        );
    };

    private static final RowMapper<ExitClearanceItemRow> ITEM_MAPPER = (rs, i) -> {
        Timestamp clearedAt = rs.getTimestamp("cleared_at");
        return new ExitClearanceItemRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("exit_case_id"),
                rs.getObject("template_id", Long.class),
                rs.getString("item_name"),
                rs.getString("pic_unit_name"),
                rs.getObject("pic_unit_id", Long.class),
                rs.getBoolean("is_client_clearance"),
                rs.getBoolean("is_mandatory"),
                rs.getString("status"),
                rs.getString("waived_reason"),
                rs.getObject("cleared_by", Long.class),
                clearedAt != null ? clearedAt.toInstant() : null,
                rs.getString("notes"),
                rs.getInt("sort_order")
        );
    };

    public boolean existsActiveExitCase(long tenantId, long employmentId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM hrms.exit_case
                WHERE tenant_id = ? AND employment_id = ? AND status NOT IN ('CANCELLED', 'CLOSED')
                """, Integer.class, tenantId, employmentId);
        return count != null && count > 0;
    }

    public BigDecimal findNegativeLeaveDays(long tenantId, long employmentId) {
        BigDecimal val = jdbcTemplate.queryForObject("""
                SELECT COALESCE(ABS(SUM(LEAST(0, entitled + carried_forward - used))), 0)
                FROM hrms.leave_balance
                WHERE tenant_id = ? AND employment_id = ?
                """, BigDecimal.class, tenantId, employmentId);
        return val != null ? val : BigDecimal.ZERO;
    }

    public List<TemplateSnapshot> findApplicableTemplates(long tenantId, long companyId) {
        return jdbcTemplate.query("""
                SELECT id, unit_code, item_name, owner_role, is_mandatory
                FROM hrms.exit_clearance_template
                WHERE tenant_id = ? AND is_active = true AND (company_id IS NULL OR company_id = ?)
                ORDER BY id
                """, (rs, i) -> new TemplateSnapshot(
                rs.getLong("id"),
                rs.getString("unit_code"),
                rs.getString("item_name"),
                rs.getString("owner_role"),
                rs.getBoolean("is_mandatory")
        ), tenantId, companyId);
    }

    public long insertCase(
            long tenantId, long companyId, long employmentId, String exitType, LocalDate resignSubmittedDate,
            LocalDate lastWorkingDay, String reason, String personalEmail, boolean personalEmailVerified,
            Long exitDocId, boolean hasNegativeLeaveBalance, BigDecimal negativeLeaveDays, long actorId
    ) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.exit_case
                    (tenant_id, company_id, employment_id, exit_type, resign_submitted_date, last_working_day,
                     reason, personal_email, personal_email_verified, exit_doc_id, status,
                     has_negative_leave_balance, negative_leave_days, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setLong(2, companyId);
            ps.setLong(3, employmentId);
            ps.setString(4, exitType);
            if (resignSubmittedDate != null) ps.setDate(5, Date.valueOf(resignSubmittedDate)); else ps.setNull(5, java.sql.Types.DATE);
            ps.setDate(6, Date.valueOf(lastWorkingDay));
            ps.setString(7, reason);
            ps.setString(8, personalEmail);
            ps.setBoolean(9, personalEmailVerified);
            if (exitDocId != null) ps.setLong(10, exitDocId); else ps.setNull(10, java.sql.Types.BIGINT);
            ps.setBoolean(11, hasNegativeLeaveBalance);
            ps.setBigDecimal(12, negativeLeaveDays);
            ps.setLong(13, actorId);
            ps.setLong(14, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public void insertItem(
            long tenantId, long exitCaseId, Long templateId, String itemName, String picUnitName,
            boolean isClientClearance, boolean isMandatory, int sortOrder, long actorId
    ) {
        jdbcTemplate.update("""
                INSERT INTO hrms.exit_clearance_item
                (tenant_id, exit_case_id, template_id, item_name, pic_unit_name, is_client_clearance,
                 is_mandatory, status, sort_order, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?)
                """, tenantId, exitCaseId, templateId, itemName, picUnitName, isClientClearance,
                isMandatory, sortOrder, actorId, actorId);
    }

    public Optional<ExitCaseRow> findCaseById(long tenantId, long id) {
        List<ExitCaseRow> rows = jdbcTemplate.query("""
                SELECT ec.id, ec.tenant_id, ec.company_id, ec.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       ec.exit_type, ec.resign_submitted_date, ec.last_working_day, ec.reason,
                       ec.personal_email, ec.personal_email_verified, ec.exit_doc_id, ec.status,
                       ec.has_negative_leave_balance, ec.negative_leave_days,
                       ec.override_reason, ec.override_by, ec.access_revoked_at,
                       ec.closed_at, ec.cancelled_at, ec.cancel_reason, ec.created_at
                FROM hrms.exit_case ec
                JOIN hrms.employment e ON e.id = ec.employment_id AND e.tenant_id = ec.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE ec.tenant_id = ? AND ec.id = ?
                """, CASE_MAPPER, tenantId, id);
        return rows.stream().findFirst();
    }

    public List<ExitCaseRow> listCases(long tenantId, Long companyId, String status, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT ec.id, ec.tenant_id, ec.company_id, ec.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       ec.exit_type, ec.resign_submitted_date, ec.last_working_day, ec.reason,
                       ec.personal_email, ec.personal_email_verified, ec.exit_doc_id, ec.status,
                       ec.has_negative_leave_balance, ec.negative_leave_days,
                       ec.override_reason, ec.override_by, ec.access_revoked_at,
                       ec.closed_at, ec.cancelled_at, ec.cancel_reason, ec.created_at
                FROM hrms.exit_case ec
                JOIN hrms.employment e ON e.id = ec.employment_id AND e.tenant_id = ec.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE ec.tenant_id = ?
                  AND (?::bigint IS NULL OR ec.company_id = ?::bigint)
                  AND (?::varchar IS NULL OR ec.status = ?::varchar)
                ORDER BY ec.last_working_day DESC, ec.id DESC
                LIMIT ? OFFSET ?
                """, CASE_MAPPER, tenantId, companyId, companyId, status, status, limit, offset);
    }

    public List<ExitClearanceItemRow> listItemsByCase(long tenantId, long exitCaseId) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, exit_case_id, template_id, item_name, pic_unit_name, pic_unit_id,
                       is_client_clearance, is_mandatory, status, waived_reason, cleared_by, cleared_at,
                       notes, sort_order
                FROM hrms.exit_clearance_item
                WHERE tenant_id = ? AND exit_case_id = ?
                ORDER BY sort_order, id
                """, ITEM_MAPPER, tenantId, exitCaseId);
    }

    public Optional<ExitClearanceItemRow> findItemById(long tenantId, long itemId) {
        List<ExitClearanceItemRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, exit_case_id, template_id, item_name, pic_unit_name, pic_unit_id,
                       is_client_clearance, is_mandatory, status, waived_reason, cleared_by, cleared_at,
                       notes, sort_order
                FROM hrms.exit_clearance_item
                WHERE tenant_id = ? AND id = ?
                """, ITEM_MAPPER, tenantId, itemId);
        return rows.stream().findFirst();
    }

    public void updateItem(long tenantId, long itemId, String status, String waivedReason,
                           Long clearedBy, Instant clearedAt, String notes, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.exit_clearance_item
                SET status = ?, waived_reason = ?, cleared_by = ?, cleared_at = ?, notes = ?,
                    updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, status, waivedReason, clearedBy,
                clearedAt != null ? Timestamp.from(clearedAt) : null,
                notes, actorId, tenantId, itemId);
    }

    public int countPendingMandatoryItems(long tenantId, long exitCaseId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM hrms.exit_clearance_item
                WHERE tenant_id = ? AND exit_case_id = ? AND is_mandatory = true AND status = 'PENDING'
                """, Integer.class, tenantId, exitCaseId);
        return count != null ? count : 0;
    }

    public boolean hasBlockingExitClearance(long tenantId, long employmentId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.exit_case ec
                JOIN hrms.exit_clearance_item eci ON eci.exit_case_id = ec.id AND eci.tenant_id = ec.tenant_id
                WHERE ec.tenant_id = ? AND ec.employment_id = ?
                  AND ec.status IN ('OPEN', 'CLEARANCE_IN_PROGRESS')
                  AND eci.is_mandatory = true AND eci.status = 'PENDING'
                """, Integer.class, tenantId, employmentId);
        return count != null && count > 0;
    }

    public void updateCaseStatus(long tenantId, long exitCaseId, String status, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.exit_case
                SET status = ?, updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, status, actorId, tenantId, exitCaseId);
    }

    public void markCaseClosed(long tenantId, long exitCaseId, String overrideReason, Long overrideBy, Instant closedAt, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.exit_case
                SET status = 'CLOSED', override_reason = ?, override_by = ?, closed_at = ?,
                    updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, overrideReason, overrideBy, Timestamp.from(closedAt), actorId, tenantId, exitCaseId);
    }

    public void markCaseCancelled(long tenantId, long exitCaseId, Instant cancelledAt, String reason, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.exit_case
                SET status = 'CANCELLED', cancelled_at = ?, cancel_reason = ?, updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, Timestamp.from(cancelledAt), reason, actorId, tenantId, exitCaseId);
    }

    public void markAccessRevoked(long tenantId, long exitCaseId, Instant revokedAt, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.exit_case
                SET access_revoked_at = COALESCE(access_revoked_at, ?), updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, Timestamp.from(revokedAt), actorId, tenantId, exitCaseId);
    }

    public List<ExitCaseRow> findDueForAccessRevocation(long tenantId, LocalDate today) {
        return jdbcTemplate.query("""
                SELECT ec.id, ec.tenant_id, ec.company_id, ec.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       ec.exit_type, ec.resign_submitted_date, ec.last_working_day, ec.reason,
                       ec.personal_email, ec.personal_email_verified, ec.exit_doc_id, ec.status,
                       ec.has_negative_leave_balance, ec.negative_leave_days,
                       ec.override_reason, ec.override_by, ec.access_revoked_at,
                       ec.closed_at, ec.cancelled_at, ec.cancel_reason, ec.created_at
                FROM hrms.exit_case ec
                JOIN hrms.employment e ON e.id = ec.employment_id AND e.tenant_id = ec.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE ec.tenant_id = ? AND ec.status <> 'CANCELLED'
                  AND ec.last_working_day < ? AND ec.access_revoked_at IS NULL
                ORDER BY ec.last_working_day, ec.id
                """, CASE_MAPPER, tenantId, Date.valueOf(today));
    }

    public int revokeActiveDelegations(long tenantId, long userId, long actorId) {
        return jdbcTemplate.update("""
                UPDATE hrms.approval_delegation
                SET status = 'REVOKED', updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND status = 'ACTIVE'
                  AND (delegator_user_id = ? OR delegate_user_id = ?)
                """, actorId, tenantId, userId, userId);
    }
}
