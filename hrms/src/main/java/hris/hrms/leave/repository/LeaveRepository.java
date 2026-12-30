package hris.hrms.leave.repository;

import hris.hrms.leave.domain.LeaveModels.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Repository
public class LeaveRepository {

    private final JdbcTemplate jdbcTemplate;

    public LeaveRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public void lockEmploymentForLeave(long tenantId, long employmentId) {
        long lockKey = (tenantId * 173L) + employmentId;
        jdbcTemplate.queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class, lockKey);
    }

    public long insertLeaveType(
            long tenantId, Long companyId, String code, String name, String behavior, String accrual,
            BigDecimal defaultQuota, BigDecimal carryMax, Integer expireMonth, boolean allowHalfDay,
            String basis, boolean allowNeg, BigDecimal maxNeg, boolean reqAdvExtra,
            boolean reqAttach, Integer reqAttachAfterDays, BigDecimal maxDaysPerReq, int levels,
            long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.leave_type (
                    tenant_id, company_id, code, name, behavior_category, accrual_method,
                    default_quota, carry_forward_max, expire_month, allow_half_day, day_count_basis,
                    allow_negative_balance, max_negative_days, require_advance_extra_approval,
                    require_attachment, require_attachment_after_days, max_days_per_request, approval_levels,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, code, name, behavior, accrual,
                defaultQuota, carryMax, expireMonth, allowHalfDay, basis,
                allowNeg, maxNeg, reqAdvExtra, reqAttach, reqAttachAfterDays, maxDaysPerReq, levels,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public Optional<LeaveTypeRow> findLeaveTypeById(long tenantId, long id) {
        return jdbcTemplate.query(
                "SELECT * FROM hrms.leave_type WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> mapLeaveType(rs),
                tenantId, id
        ).stream().findFirst();
    }

    public List<LeaveTypeRow> listLeaveTypes(long tenantId) {
        return jdbcTemplate.query(
                "SELECT * FROM hrms.leave_type WHERE tenant_id = ? AND is_active = true ORDER BY code ASC",
                (rs, rowNum) -> mapLeaveType(rs),
                tenantId
        );
    }

    public Optional<LeaveBalanceRow> lockAndFindBalance(long tenantId, long employmentId, long leaveTypeId, int year) {
        return jdbcTemplate.query(
                """
                SELECT * FROM hrms.leave_balance
                WHERE tenant_id = ? AND employment_id = ? AND leave_type_id = ? AND period_year = ?
                FOR UPDATE
                """,
                (rs, rowNum) -> mapBalance(rs),
                tenantId, employmentId, leaveTypeId, year
        ).stream().findFirst();
    }

    public long insertBalance(
            long tenantId, long employmentId, long leaveTypeId, int year,
            BigDecimal entitled, BigDecimal minBalanceAllowed, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.leave_balance (
                    tenant_id, employment_id, leave_type_id, period_year,
                    entitled, carried_forward, used, reserved, min_balance_allowed,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, 0, 0, 0, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, leaveTypeId, year, entitled, minBalanceAllowed,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public void updateBalance(
            long tenantId, long balanceId, BigDecimal entitled, BigDecimal used, BigDecimal reserved,
            long actorId, Instant now
    ) {
        jdbcTemplate.update(
                """
                UPDATE hrms.leave_balance
                SET entitled = ?, used = ?, reserved = ?, updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ?
                """,
                entitled, used, reserved, Timestamp.from(now), actorId, tenantId, balanceId
        );
    }

    public void insertLedger(
            long tenantId, long balanceId, String entryType, BigDecimal delta,
            String refType, Long refId, String reason, long actorId, Instant now
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO hrms.leave_balance_ledger (
                    tenant_id, leave_balance_id, entry_type, delta_days, ref_type, ref_id, reason, created_by, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                tenantId, balanceId, entryType, delta, refType, refId, reason, actorId, Timestamp.from(now)
        );
    }

    public List<LeaveRequestRow> findOverlappingActiveRequests(long tenantId, long employmentId, LocalDate start, LocalDate end) {
        return jdbcTemplate.query(
                """
                SELECT * FROM hrms.leave_request
                WHERE tenant_id = ? AND employment_id = ?
                  AND status IN ('PENDING', 'APPROVED', 'NEED_REVISION')
                  AND start_date <= ? AND end_date >= ?
                """,
                (rs, rowNum) -> mapRequest(rs),
                tenantId, employmentId, Date.valueOf(end), Date.valueOf(start)
        );
    }

    public long insertLeaveRequest(
            long tenantId, long employmentId, long leaveTypeId, String kind,
            LocalDate start, LocalDate end, LocalTime startTime, LocalTime endTime,
            BigDecimal totalDays, String status, boolean backdate, boolean advanceLeave,
            Instant submittedAt, Instant slaDueAt, String reason, Long docId, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.leave_request (
                    tenant_id, employment_id, leave_type_id, request_kind, start_date, end_date,
                    start_time, end_time, total_days, status, is_backdate, is_advance_leave,
                    submitted_at, sla_due_at, reason, attachment_doc_id,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, leaveTypeId, kind, Date.valueOf(start), Date.valueOf(end),
                startTime != null ? Time.valueOf(startTime) : null,
                endTime != null ? Time.valueOf(endTime) : null,
                totalDays, status, backdate, advanceLeave,
                Timestamp.from(submittedAt), slaDueAt != null ? Timestamp.from(slaDueAt) : null,
                reason, docId, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public Optional<LeaveRequestRow> findRequestById(long tenantId, long id) {
        return jdbcTemplate.query(
                "SELECT * FROM hrms.leave_request WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> mapRequest(rs),
                tenantId, id
        ).stream().findFirst();
    }

    public List<LeaveRequestRow> listRequests(long tenantId, int limit, int offset) {
        return jdbcTemplate.query(
                "SELECT * FROM hrms.leave_request WHERE tenant_id = ? ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapRequest(rs),
                tenantId, limit, offset
        );
    }

    public void updateRequestStatus(
            long tenantId, long requestId, String status, Instant revisionDueAt, String reason, long actorId, Instant now
    ) {
        jdbcTemplate.update(
                """
                UPDATE hrms.leave_request
                SET status = ?, revision_due_at = ?, reason = COALESCE(?, reason), updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ?
                """,
                status, revisionDueAt != null ? Timestamp.from(revisionDueAt) : null,
                reason, Timestamp.from(now), actorId, tenantId, requestId
        );
    }

    public void insertApprovalStep(
            long tenantId, String entityType, long entityId, int level, long approverUserId, long actorId, Instant now
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO hrms.approval_step (
                    tenant_id, entity_type, entity_id, level, assigned_approver_user_id, status,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, ?)
                """,
                tenantId, entityType, entityId, level, approverUserId,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        );
    }

    public List<ApprovalStepRow> findApprovalSteps(long tenantId, String entityType, long entityId) {
        return jdbcTemplate.query(
                "SELECT * FROM hrms.approval_step WHERE tenant_id = ? AND entity_type = ? AND entity_id = ? ORDER BY level ASC",
                (rs, rowNum) -> new ApprovalStepRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getString("entity_type"),
                        rs.getLong("entity_id"), rs.getInt("level"), rs.getLong("assigned_approver_user_id"),
                        (Long) rs.getObject("acted_by_user_id"),
                        (Long) rs.getObject("delegated_from_user_id"),
                        (Long) rs.getObject("escalated_from_user_id"),
                        rs.getString("status"), rs.getString("reason"),
                        rs.getTimestamp("acted_at") != null ? rs.getTimestamp("acted_at").toInstant() : null
                ),
                tenantId, entityType, entityId
        );
    }

    public void updateApprovalStep(
            long tenantId, long stepId, String status, long actedByUserId,
            Long delegatedFrom, Long escalatedFrom, String reason, Instant now
    ) {
        jdbcTemplate.update(
                """
                UPDATE hrms.approval_step
                SET status = ?, acted_by_user_id = ?, delegated_from_user_id = ?, escalated_from_user_id = ?,
                    reason = ?, acted_at = ?, updated_at = ?, updated_by = ?
                WHERE tenant_id = ? AND id = ?
                """,
                status, actedByUserId, delegatedFrom, escalatedFrom,
                reason, Timestamp.from(now), Timestamp.from(now), actedByUserId, tenantId, stepId
        );
    }

    public void resetStepsToPending(long tenantId, String entityType, long entityId, long actorId, Instant now) {
        jdbcTemplate.update(
                """
                UPDATE hrms.approval_step
                SET status = 'PENDING', acted_by_user_id = NULL, delegated_from_user_id = NULL,
                    escalated_from_user_id = NULL, reason = NULL, acted_at = NULL, updated_at = ?, updated_by = ?
                WHERE tenant_id = ? AND entity_type = ? AND entity_id = ?
                """,
                Timestamp.from(now), actorId, tenantId, entityType, entityId
        );
    }

    public boolean hasActiveDelegation(long tenantId, long delegatorUserId, long delegateUserId, LocalDate onDate) {
        Boolean exists = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS(
                    SELECT 1 FROM hrms.approval_delegation
                    WHERE tenant_id = ? AND delegator_user_id = ? AND delegate_user_id = ?
                      AND status = 'ACTIVE' AND ? BETWEEN start_date AND end_date
                )
                """,
                Boolean.class,
                tenantId, delegatorUserId, delegateUserId, Date.valueOf(onDate)
        );
        return Boolean.TRUE.equals(exists);
    }

    public boolean isUserActiveForDelegation(long tenantId, long userId) {
        Boolean ok = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS(
                    SELECT 1 FROM hrms.user_account ua
                    WHERE ua.tenant_id = ? AND ua.id = ? AND ua.status = 'ACTIVE'
                      AND NOT EXISTS (
                          SELECT 1 FROM hrms.employment e
                          WHERE e.tenant_id = ua.tenant_id AND e.person_id = ua.person_id
                            AND e.employment_status IN ('RESIGNED', 'TERMINATED')
                      )
                )
                """,
                Boolean.class,
                tenantId, userId
        );
        return Boolean.TRUE.equals(ok);
    }

    public long insertDelegation(
            long tenantId, long delegatorUserId, long delegateUserId, String requestTypesJson,
            LocalDate start, LocalDate end, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.approval_delegation (
                    tenant_id, delegator_user_id, delegate_user_id, request_types, start_date, end_date,
                    status, created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?::jsonb, ?, ?, 'ACTIVE', ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, delegatorUserId, delegateUserId, requestTypesJson,
                Date.valueOf(start), Date.valueOf(end),
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<LeaveRequestRow> findExpiredNeedRevision(long tenantId, Instant now) {
        return jdbcTemplate.query(
                "SELECT * FROM hrms.leave_request WHERE tenant_id = ? AND status = 'NEED_REVISION' AND revision_due_at IS NOT NULL AND revision_due_at <= ?",
                (rs, rowNum) -> mapRequest(rs),
                tenantId, Timestamp.from(now)
        );
    }

    public List<Long> findOverdueLeaveIds(long tenantId, Instant now) {
        return jdbcTemplate.queryForList(
                "SELECT id FROM hrms.leave_request WHERE tenant_id = ? AND status = 'PENDING' AND sla_due_at IS NOT NULL AND sla_due_at <= ?",
                Long.class,
                tenantId, Timestamp.from(now)
        );
    }

    public void markPendingStepOverdue(long tenantId, String entityType, long entityId, Instant now) {
        jdbcTemplate.update(
                """
                UPDATE hrms.approval_step
                SET status = 'OVERDUE', updated_at = ?
                WHERE tenant_id = ? AND entity_type = ? AND entity_id = ? AND status = 'PENDING'
                """,
                Timestamp.from(now), tenantId, entityType, entityId
        );
    }

    private static LeaveTypeRow mapLeaveType(ResultSet rs) throws SQLException {
        return new LeaveTypeRow(
                rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"),
                rs.getString("code"), rs.getString("name"), rs.getString("behavior_category"),
                rs.getString("accrual_method"), rs.getBigDecimal("default_quota"),
                rs.getBigDecimal("carry_forward_max"), (Integer) rs.getObject("expire_month"),
                rs.getBoolean("allow_half_day"), rs.getString("day_count_basis"),
                rs.getBoolean("allow_negative_balance"), rs.getBigDecimal("max_negative_days"),
                rs.getBoolean("require_advance_extra_approval"), rs.getBoolean("require_attachment"),
                (Integer) rs.getObject("require_attachment_after_days"), rs.getBigDecimal("max_days_per_request"),
                rs.getInt("approval_levels"), rs.getBoolean("is_active"), rs.getInt("version")
        );
    }

    private static LeaveBalanceRow mapBalance(ResultSet rs) throws SQLException {
        return new LeaveBalanceRow(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                rs.getLong("leave_type_id"), rs.getInt("period_year"),
                rs.getBigDecimal("entitled"), rs.getBigDecimal("carried_forward"),
                rs.getBigDecimal("used"), rs.getBigDecimal("reserved"),
                rs.getBigDecimal("min_balance_allowed"), rs.getInt("version")
        );
    }

    private static LeaveRequestRow mapRequest(ResultSet rs) throws SQLException {
        return new LeaveRequestRow(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                rs.getLong("leave_type_id"), rs.getString("request_kind"),
                rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(),
                rs.getTime("start_time") != null ? rs.getTime("start_time").toLocalTime() : null,
                rs.getTime("end_time") != null ? rs.getTime("end_time").toLocalTime() : null,
                rs.getBigDecimal("total_days"), rs.getString("status"),
                rs.getBoolean("is_backdate"), rs.getBoolean("is_advance_leave"),
                rs.getTimestamp("submitted_at") != null ? rs.getTimestamp("submitted_at").toInstant() : null,
                rs.getTimestamp("sla_due_at") != null ? rs.getTimestamp("sla_due_at").toInstant() : null,
                rs.getTimestamp("revision_due_at") != null ? rs.getTimestamp("revision_due_at").toInstant() : null,
                rs.getString("reason"), rs.getInt("version")
        );
    }
}
