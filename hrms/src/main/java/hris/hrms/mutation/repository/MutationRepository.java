package hris.hrms.mutation.repository;

import hris.hrms.mutation.domain.MutationModels.MutationRequestRow;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public class MutationRepository {

    private final JdbcTemplate jdbcTemplate;

    public MutationRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private static final RowMapper<MutationRequestRow> MAPPER = (rs, i) -> {
        Timestamp appliedAt = rs.getTimestamp("applied_at");
        return new MutationRequestRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("employment_id"),
                rs.getString("employee_code"),
                rs.getString("employee_name"),
                rs.getString("mutation_type"),
                rs.getDate("effective_date").toLocalDate(),
                rs.getLong("from_company_id"),
                rs.getLong("to_company_id"),
                rs.getObject("from_site_id", Long.class),
                rs.getObject("to_site_id", Long.class),
                rs.getObject("from_unit_id", Long.class),
                rs.getObject("to_unit_id", Long.class),
                rs.getObject("from_position_id", Long.class),
                rs.getObject("to_position_id", Long.class),
                rs.getObject("from_manager_user_id", Long.class),
                rs.getObject("to_manager_user_id", Long.class),
                rs.getString("pending_approval_policy"),
                rs.getString("status"),
                rs.getString("sp_override_reason"),
                rs.getString("notes"),
                appliedAt != null ? appliedAt.toInstant() : null,
                rs.getTimestamp("created_at").toInstant()
        );
    };

    public boolean existsActiveScheduledConflict(long tenantId, long employmentId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.mutation_request
                WHERE tenant_id = ? AND employment_id = ? AND status IN ('SCHEDULED', 'PENDING_APPROVAL')
                """, Integer.class, tenantId, employmentId);
        return count != null && count > 0;
    }

    public long insert(
            long tenantId, long employmentId, String mutationType, LocalDate effectiveDate,
            long fromCompanyId, long toCompanyId, Long fromSiteId, Long toSiteId,
            Long fromUnitId, Long toUnitId, Long fromPositionId, Long toPositionId,
            Long fromManagerUserId, Long toManagerUserId, String pendingApprovalPolicy,
            String status, String spOverrideReason, String notes, Instant appliedAt, long actorId
    ) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.mutation_request
                    (tenant_id, employment_id, mutation_type, effective_date,
                     from_company_id, to_company_id, from_site_id, to_site_id,
                     from_unit_id, to_unit_id, from_position_id, to_position_id,
                     from_manager_user_id, to_manager_user_id, pending_approval_policy,
                     status, sp_override_reason, notes, applied_at, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setLong(2, employmentId);
            ps.setString(3, mutationType);
            ps.setDate(4, Date.valueOf(effectiveDate));
            ps.setLong(5, fromCompanyId);
            ps.setLong(6, toCompanyId);
            if (fromSiteId != null) ps.setLong(7, fromSiteId); else ps.setNull(7, java.sql.Types.BIGINT);
            if (toSiteId != null) ps.setLong(8, toSiteId); else ps.setNull(8, java.sql.Types.BIGINT);
            if (fromUnitId != null) ps.setLong(9, fromUnitId); else ps.setNull(9, java.sql.Types.BIGINT);
            if (toUnitId != null) ps.setLong(10, toUnitId); else ps.setNull(10, java.sql.Types.BIGINT);
            if (fromPositionId != null) ps.setLong(11, fromPositionId); else ps.setNull(11, java.sql.Types.BIGINT);
            if (toPositionId != null) ps.setLong(12, toPositionId); else ps.setNull(12, java.sql.Types.BIGINT);
            if (fromManagerUserId != null) ps.setLong(13, fromManagerUserId); else ps.setNull(13, java.sql.Types.BIGINT);
            if (toManagerUserId != null) ps.setLong(14, toManagerUserId); else ps.setNull(14, java.sql.Types.BIGINT);
            ps.setString(15, pendingApprovalPolicy);
            ps.setString(16, status);
            ps.setString(17, spOverrideReason);
            ps.setString(18, notes);
            if (appliedAt != null) ps.setTimestamp(19, Timestamp.from(appliedAt)); else ps.setNull(19, java.sql.Types.TIMESTAMP);
            ps.setLong(20, actorId);
            ps.setLong(21, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public Optional<MutationRequestRow> findById(long tenantId, long id) {
        List<MutationRequestRow> rows = jdbcTemplate.query("""
                SELECT mr.id, mr.tenant_id, mr.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       mr.mutation_type, mr.effective_date,
                       mr.from_company_id, mr.to_company_id, mr.from_site_id, mr.to_site_id,
                       mr.from_unit_id, mr.to_unit_id, mr.from_position_id, mr.to_position_id,
                       mr.from_manager_user_id, mr.to_manager_user_id, mr.pending_approval_policy,
                       mr.status, mr.sp_override_reason, mr.notes, mr.applied_at, mr.created_at
                FROM hrms.mutation_request mr
                JOIN hrms.employment e ON e.id = mr.employment_id AND e.tenant_id = mr.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE mr.tenant_id = ? AND mr.id = ?
                """, MAPPER, tenantId, id);
        return rows.stream().findFirst();
    }

    public List<MutationRequestRow> list(long tenantId, Long employmentId, String status, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT mr.id, mr.tenant_id, mr.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       mr.mutation_type, mr.effective_date,
                       mr.from_company_id, mr.to_company_id, mr.from_site_id, mr.to_site_id,
                       mr.from_unit_id, mr.to_unit_id, mr.from_position_id, mr.to_position_id,
                       mr.from_manager_user_id, mr.to_manager_user_id, mr.pending_approval_policy,
                       mr.status, mr.sp_override_reason, mr.notes, mr.applied_at, mr.created_at
                FROM hrms.mutation_request mr
                JOIN hrms.employment e ON e.id = mr.employment_id AND e.tenant_id = mr.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE mr.tenant_id = ?
                  AND (?::bigint IS NULL OR mr.employment_id = ?::bigint)
                  AND (?::varchar IS NULL OR mr.status = ?::varchar)
                ORDER BY mr.effective_date DESC, mr.id DESC
                LIMIT ? OFFSET ?
                """, MAPPER, tenantId, employmentId, employmentId, status, status, limit, offset);
    }

    public List<MutationRequestRow> findDueScheduled(long tenantId, LocalDate today) {
        return jdbcTemplate.query("""
                SELECT mr.id, mr.tenant_id, mr.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       mr.mutation_type, mr.effective_date,
                       mr.from_company_id, mr.to_company_id, mr.from_site_id, mr.to_site_id,
                       mr.from_unit_id, mr.to_unit_id, mr.from_position_id, mr.to_position_id,
                       mr.from_manager_user_id, mr.to_manager_user_id, mr.pending_approval_policy,
                       mr.status, mr.sp_override_reason, mr.notes, mr.applied_at, mr.created_at
                FROM hrms.mutation_request mr
                JOIN hrms.employment e ON e.id = mr.employment_id AND e.tenant_id = mr.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE mr.tenant_id = ? AND mr.status = 'SCHEDULED' AND mr.effective_date <= ?
                ORDER BY mr.effective_date, mr.id
                """, MAPPER, tenantId, Date.valueOf(today));
    }

    public void updateStatus(long tenantId, long id, String status, Instant appliedAt, String notes, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.mutation_request
                SET status = ?, applied_at = COALESCE(?, applied_at), notes = COALESCE(?, notes),
                    updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, status, appliedAt != null ? Timestamp.from(appliedAt) : null, notes, actorId, tenantId, id);
    }

    public void updateEmploymentEmployerCompany(long tenantId, long employmentId, long employerCompanyId, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.employment
                SET employer_company_id = ?, updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, employerCompanyId, actorId, tenantId, employmentId);
    }

    public int reroutePendingApprovalsForEmployee(
            long tenantId, long employmentId, long oldManagerUserId, long newManagerUserId, long actorId
    ) {
        int updated = 0;
        updated += jdbcTemplate.update("""
                UPDATE hrms.approval_step aps
                SET assigned_approver_user_id = ?, updated_by = ?, updated_at = NOW()
                FROM hrms.leave_request lr
                WHERE aps.tenant_id = ? AND aps.entity_type = 'LEAVE_REQUEST'
                  AND aps.entity_id = lr.id AND lr.tenant_id = aps.tenant_id
                  AND lr.employment_id = ? AND aps.status = 'PENDING' AND aps.assigned_approver_user_id = ?
                """, newManagerUserId, actorId, tenantId, employmentId, oldManagerUserId);
        updated += jdbcTemplate.update("""
                UPDATE hrms.approval_step aps
                SET assigned_approver_user_id = ?, updated_by = ?, updated_at = NOW()
                FROM hrms.attendance_correction_request acr
                WHERE aps.tenant_id = ? AND aps.entity_type = 'ATTENDANCE_CORRECTION'
                  AND aps.entity_id = acr.id AND acr.tenant_id = aps.tenant_id
                  AND acr.employment_id = ? AND aps.status = 'PENDING' AND aps.assigned_approver_user_id = ?
                """, newManagerUserId, actorId, tenantId, employmentId, oldManagerUserId);
        updated += jdbcTemplate.update("""
                UPDATE hrms.approval_step aps
                SET assigned_approver_user_id = ?, updated_by = ?, updated_at = NOW()
                FROM hrms.overtime_entry oe
                WHERE aps.tenant_id = ? AND aps.entity_type = 'OVERTIME_ENTRY'
                  AND aps.entity_id = oe.id AND oe.tenant_id = aps.tenant_id
                  AND oe.employment_id = ? AND aps.status = 'PENDING' AND aps.assigned_approver_user_id = ?
                """, newManagerUserId, actorId, tenantId, employmentId, oldManagerUserId);
        return updated;
    }

    public int rerouteAllPendingApprovalsFromManager(long tenantId, long oldManagerUserId, long fallbackApproverUserId, long actorId) {
        return jdbcTemplate.update("""
                UPDATE hrms.approval_step
                SET assigned_approver_user_id = ?, updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND status = 'PENDING' AND assigned_approver_user_id = ?
                """, fallbackApproverUserId, actorId, tenantId, oldManagerUserId);
    }
}
