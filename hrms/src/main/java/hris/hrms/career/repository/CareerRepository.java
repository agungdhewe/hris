package hris.hrms.career.repository;

import hris.hrms.career.domain.CareerModels.CareerHistoryRow;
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
public class CareerRepository {

    private final JdbcTemplate jdbcTemplate;

    public CareerRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private static final RowMapper<CareerHistoryRow> MAPPER = (rs, i) -> {
        Timestamp appliedAt = rs.getTimestamp("applied_at");
        return new CareerHistoryRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("company_id"),
                rs.getLong("employment_id"),
                rs.getString("employee_code"),
                rs.getString("employee_name"),
                rs.getInt("sequence_no"),
                rs.getString("change_type"),
                rs.getDate("effective_date").toLocalDate(),
                rs.getObject("old_unit_id", Long.class),
                rs.getObject("new_unit_id", Long.class),
                rs.getObject("old_position_id", Long.class),
                rs.getObject("new_position_id", Long.class),
                rs.getString("old_grade"),
                rs.getString("new_grade"),
                rs.getString("old_employment_type"),
                rs.getString("new_employment_type"),
                rs.getString("sk_number"),
                rs.getObject("sk_doc_id", Long.class),
                rs.getString("status"),
                rs.getString("sp_override_reason"),
                rs.getString("notes"),
                appliedAt != null ? appliedAt.toInstant() : null,
                rs.getTimestamp("created_at").toInstant()
        );
    };

    public int nextSequenceNo(long tenantId, long employmentId) {
        Integer maxSeq = jdbcTemplate.queryForObject("""
                SELECT COALESCE(MAX(sequence_no), 0)
                FROM hrms.career_history
                WHERE tenant_id = ? AND employment_id = ?
                """, Integer.class, tenantId, employmentId);
        return (maxSeq != null ? maxSeq : 0) + 1;
    }

    public long insert(
            long tenantId, long companyId, long employmentId, int sequenceNo, String changeType,
            LocalDate effectiveDate, Long oldUnitId, Long newUnitId, Long oldPositionId, Long newPositionId,
            String oldGrade, String newGrade, String oldEmploymentType, String newEmploymentType,
            String skNumber, Long skDocId, String status, String spOverrideReason, String notes,
            Instant appliedAt, long actorId
    ) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.career_history
                    (tenant_id, company_id, employment_id, sequence_no, change_type, effective_date,
                     old_unit_id, new_unit_id, old_position_id, new_position_id, old_grade, new_grade,
                     old_employment_type, new_employment_type, sk_number, sk_doc_id, status,
                     sp_override_reason, notes, applied_at, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setLong(2, companyId);
            ps.setLong(3, employmentId);
            ps.setInt(4, sequenceNo);
            ps.setString(5, changeType);
            ps.setDate(6, Date.valueOf(effectiveDate));
            if (oldUnitId != null) ps.setLong(7, oldUnitId); else ps.setNull(7, java.sql.Types.BIGINT);
            if (newUnitId != null) ps.setLong(8, newUnitId); else ps.setNull(8, java.sql.Types.BIGINT);
            if (oldPositionId != null) ps.setLong(9, oldPositionId); else ps.setNull(9, java.sql.Types.BIGINT);
            if (newPositionId != null) ps.setLong(10, newPositionId); else ps.setNull(10, java.sql.Types.BIGINT);
            ps.setString(11, oldGrade);
            ps.setString(12, newGrade);
            ps.setString(13, oldEmploymentType);
            ps.setString(14, newEmploymentType);
            ps.setString(15, skNumber);
            if (skDocId != null) ps.setLong(16, skDocId); else ps.setNull(16, java.sql.Types.BIGINT);
            ps.setString(17, status);
            ps.setString(18, spOverrideReason);
            ps.setString(19, notes);
            if (appliedAt != null) ps.setTimestamp(20, Timestamp.from(appliedAt)); else ps.setNull(20, java.sql.Types.TIMESTAMP);
            ps.setLong(21, actorId);
            ps.setLong(22, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public Optional<CareerHistoryRow> findById(long tenantId, long id) {
        List<CareerHistoryRow> rows = jdbcTemplate.query("""
                SELECT ch.id, ch.tenant_id, ch.company_id, ch.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       ch.sequence_no, ch.change_type, ch.effective_date,
                       ch.old_unit_id, ch.new_unit_id, ch.old_position_id, ch.new_position_id,
                       ch.old_grade, ch.new_grade, ch.old_employment_type, ch.new_employment_type,
                       ch.sk_number, ch.sk_doc_id, ch.status, ch.sp_override_reason, ch.notes,
                       ch.applied_at, ch.created_at
                FROM hrms.career_history ch
                JOIN hrms.employment e ON e.id = ch.employment_id AND e.tenant_id = ch.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE ch.tenant_id = ? AND ch.id = ?
                """, MAPPER, tenantId, id);
        return rows.stream().findFirst();
    }

    public List<CareerHistoryRow> list(long tenantId, Long companyId, Long employmentId, String status, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT ch.id, ch.tenant_id, ch.company_id, ch.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       ch.sequence_no, ch.change_type, ch.effective_date,
                       ch.old_unit_id, ch.new_unit_id, ch.old_position_id, ch.new_position_id,
                       ch.old_grade, ch.new_grade, ch.old_employment_type, ch.new_employment_type,
                       ch.sk_number, ch.sk_doc_id, ch.status, ch.sp_override_reason, ch.notes,
                       ch.applied_at, ch.created_at
                FROM hrms.career_history ch
                JOIN hrms.employment e ON e.id = ch.employment_id AND e.tenant_id = ch.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE ch.tenant_id = ?
                  AND (?::bigint IS NULL OR ch.company_id = ?::bigint)
                  AND (?::bigint IS NULL OR ch.employment_id = ?::bigint)
                  AND (?::varchar IS NULL OR ch.status = ?::varchar)
                ORDER BY ch.effective_date DESC, ch.sequence_no DESC
                LIMIT ? OFFSET ?
                """, MAPPER, tenantId, companyId, companyId, employmentId, employmentId, status, status, limit, offset);
    }

    public List<CareerHistoryRow> findDueScheduled(long tenantId, LocalDate today) {
        return jdbcTemplate.query("""
                SELECT ch.id, ch.tenant_id, ch.company_id, ch.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       ch.sequence_no, ch.change_type, ch.effective_date,
                       ch.old_unit_id, ch.new_unit_id, ch.old_position_id, ch.new_position_id,
                       ch.old_grade, ch.new_grade, ch.old_employment_type, ch.new_employment_type,
                       ch.sk_number, ch.sk_doc_id, ch.status, ch.sp_override_reason, ch.notes,
                       ch.applied_at, ch.created_at
                FROM hrms.career_history ch
                JOIN hrms.employment e ON e.id = ch.employment_id AND e.tenant_id = ch.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE ch.tenant_id = ? AND ch.status = 'SCHEDULED' AND ch.effective_date <= ?
                ORDER BY ch.effective_date, ch.sequence_no
                """, MAPPER, tenantId, Date.valueOf(today));
    }

    public void updateStatus(long tenantId, long id, String status, Instant appliedAt, String notes, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.career_history
                SET status = ?, applied_at = COALESCE(?, applied_at), notes = COALESCE(?, notes),
                    updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, status, appliedAt != null ? Timestamp.from(appliedAt) : null, notes, actorId, tenantId, id);
    }

    public void updateEmploymentType(long tenantId, long employmentId, String employmentType, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.employment
                SET employment_type = ?, updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, employmentType, actorId, tenantId, employmentId);
    }
}
