package hris.hrms.shift.repository;

import hris.hrms.shift.domain.ShiftModels.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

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
public class ShiftRepository {

    private final JdbcTemplate jdbcTemplate;

    public ShiftRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public long insertShift(
            long tenantId, Long companyId, String shiftCode, String name,
            LocalTime startTime, LocalTime endTime, boolean crossDay, boolean irregular,
            int breakMinutes, LocalTime breakStart, LocalTime breakEnd,
            String breakMode, String graceMode,
            Integer inWin, Integer outWin, Integer lateGrace, Integer earlyGrace,
            long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.shift (
                    tenant_id, company_id, shift_code, name, start_time, end_time,
                    is_cross_day, is_irregular, break_minutes, scheduled_break_start, scheduled_break_end,
                    break_mode, grace_mode, in_window_minutes, out_window_minutes,
                    late_grace_minutes, early_leave_grace_minutes,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, shiftCode, name, Time.valueOf(startTime), Time.valueOf(endTime),
                crossDay, irregular, breakMinutes,
                breakStart != null ? Time.valueOf(breakStart) : null,
                breakEnd != null ? Time.valueOf(breakEnd) : null,
                breakMode, graceMode, inWin, outWin, lateGrace, earlyGrace,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public Optional<ShiftRow> findShiftById(long tenantId, long shiftId) {
        return jdbcTemplate.query(
                "SELECT * FROM hrms.shift WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> mapShift(rs),
                tenantId, shiftId
        ).stream().findFirst();
    }

    public Optional<ShiftRow> findShiftByCode(long tenantId, String shiftCode) {
        return jdbcTemplate.query(
                "SELECT * FROM hrms.shift WHERE tenant_id = ? AND upper(shift_code) = upper(?) AND is_active = true LIMIT 1",
                (rs, rowNum) -> mapShift(rs),
                tenantId, shiftCode
        ).stream().findFirst();
    }

    public List<ShiftRow> listShifts(long tenantId, int limit, int offset) {
        return jdbcTemplate.query(
                "SELECT * FROM hrms.shift WHERE tenant_id = ? ORDER BY shift_code ASC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapShift(rs),
                tenantId, limit, offset
        );
    }

    public boolean isShiftReferenced(long tenantId, long shiftId) {
        Boolean ref = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM hrms.shift_assignment WHERE tenant_id = ? AND shift_id = ? AND deleted_at IS NULL)",
                Boolean.class,
                tenantId, shiftId
        );
        return Boolean.TRUE.equals(ref);
    }

    public int deactivateShift(long tenantId, long shiftId, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.shift SET is_active = false, updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND is_active = true",
                Timestamp.from(now), actorId, tenantId, shiftId
        );
    }

    public long insertShiftPattern(long tenantId, Long companyId, String code, String name, int cycleDays, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.shift_pattern (tenant_id, company_id, pattern_code, name, cycle_days, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, companyId, code, name, cycleDays, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public void insertShiftPatternDetail(long tenantId, long patternId, int dayNo, Long shiftId, boolean dayOff, long actorId, Instant now) {
        jdbcTemplate.update(
                """
                INSERT INTO hrms.shift_pattern_detail (tenant_id, shift_pattern_id, day_no, shift_id, is_day_off, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                tenantId, patternId, dayNo, shiftId, dayOff, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        );
    }

    public void lockEmploymentForShift(long tenantId, long employmentId) {
        long lockKey = (tenantId * 97L) + employmentId;
        jdbcTemplate.queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class, lockKey);
    }

    public List<ShiftAssignmentRow> findAssignmentsInRange(long tenantId, long employmentId, LocalDate fromDate, LocalDate toDate) {
        return jdbcTemplate.query(
                """
                SELECT sa.id, sa.tenant_id, sa.employment_id, sa.site_id, sa.work_date, sa.shift_id,
                       sa.is_day_off, sa.source, sa.version, s.start_time, s.end_time, COALESCE(s.is_cross_day, false) AS is_cross_day
                FROM hrms.shift_assignment sa
                LEFT JOIN hrms.shift s ON s.tenant_id = sa.tenant_id AND s.id = sa.shift_id
                WHERE sa.tenant_id = ? AND sa.employment_id = ? AND sa.work_date BETWEEN ? AND ? AND sa.deleted_at IS NULL
                ORDER BY sa.work_date ASC, sa.id ASC
                """,
                (rs, rowNum) -> new ShiftAssignmentRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                        rs.getLong("site_id"), rs.getDate("work_date").toLocalDate(),
                        (Long) rs.getObject("shift_id"), rs.getBoolean("is_day_off"),
                        rs.getString("source"), rs.getInt("version"),
                        rs.getTime("start_time") != null ? rs.getTime("start_time").toLocalTime() : null,
                        rs.getTime("end_time") != null ? rs.getTime("end_time").toLocalTime() : null,
                        rs.getBoolean("is_cross_day")
                ),
                tenantId, employmentId, Date.valueOf(fromDate), Date.valueOf(toDate)
        );
    }

    public List<ShiftAssignmentRow> listAssignments(long tenantId, LocalDate fromDate, LocalDate toDate, int limit, int offset) {
        return jdbcTemplate.query(
                """
                SELECT sa.id, sa.tenant_id, sa.employment_id, sa.site_id, sa.work_date, sa.shift_id,
                       sa.is_day_off, sa.source, sa.version, s.start_time, s.end_time, COALESCE(s.is_cross_day, false) AS is_cross_day
                FROM hrms.shift_assignment sa
                LEFT JOIN hrms.shift s ON s.tenant_id = sa.tenant_id AND s.id = sa.shift_id
                WHERE sa.tenant_id = ? AND sa.work_date BETWEEN ? AND ? AND sa.deleted_at IS NULL
                ORDER BY sa.work_date DESC, sa.id DESC
                LIMIT ? OFFSET ?
                """,
                (rs, rowNum) -> new ShiftAssignmentRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                        rs.getLong("site_id"), rs.getDate("work_date").toLocalDate(),
                        (Long) rs.getObject("shift_id"), rs.getBoolean("is_day_off"),
                        rs.getString("source"), rs.getInt("version"),
                        rs.getTime("start_time") != null ? rs.getTime("start_time").toLocalTime() : null,
                        rs.getTime("end_time") != null ? rs.getTime("end_time").toLocalTime() : null,
                        rs.getBoolean("is_cross_day")
                ),
                tenantId, Date.valueOf(fromDate), Date.valueOf(toDate), limit, offset
        );
    }

    public long insertShiftAssignment(
            long tenantId, long employmentId, long siteId, LocalDate workDate,
            Long shiftId, boolean dayOff, String source, long actorId, Instant now
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.shift_assignment (
                    tenant_id, employment_id, site_id, work_date, shift_id, is_day_off, source,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, siteId, Date.valueOf(workDate), shiftId, dayOff, source,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public int softDeleteShiftAssignment(long tenantId, long assignmentId, long actorId, String reason, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.shift_assignment SET deleted_at = ?, deleted_by = ?, delete_reason = ?, updated_at = ?, updated_by = ? WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL",
                Timestamp.from(now), actorId, reason, Timestamp.from(now), actorId, tenantId, assignmentId
        );
    }

    public Optional<Long> findEmploymentIdByCode(long tenantId, String employeeCode) {
        return jdbcTemplate.query(
                "SELECT id FROM hrms.employment WHERE tenant_id = ? AND employee_code = ? AND employment_status IN ('ACTIVE', 'BENCH') LIMIT 1",
                (rs, rowNum) -> rs.getLong("id"),
                tenantId, employeeCode
        ).stream().findFirst();
    }

    public boolean isEmploymentAssignedToSupervisorScope(long tenantId, long employmentId, long supervisorUserId) {
        Boolean ok = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS(
                    SELECT 1
                    FROM hrms.assignment a
                    JOIN hrms.role_assignment ra
                      ON ra.tenant_id = a.tenant_id
                     AND ra.user_account_id = ?
                     AND ra.role_code = 'CLIENT_SUPERVISOR'
                     AND ra.is_active = true
                    WHERE a.tenant_id = ?
                      AND a.employment_id = ?
                      AND a.is_primary = true
                      AND a.status = 'ACTIVE'
                      AND a.work_company_id = ra.scope_company_id
                      AND (ra.scope_site_id IS NULL OR a.site_id = ra.scope_site_id)
                )
                """,
                Boolean.class,
                supervisorUserId, tenantId, employmentId
        );
        return Boolean.TRUE.equals(ok);
    }

    private static ShiftRow mapShift(ResultSet rs) throws SQLException {
        return new ShiftRow(
                rs.getLong("id"), rs.getLong("tenant_id"), (Long) rs.getObject("company_id"),
                rs.getString("shift_code"), rs.getString("name"),
                rs.getTime("start_time").toLocalTime(), rs.getTime("end_time").toLocalTime(),
                rs.getBoolean("is_cross_day"), rs.getBoolean("is_irregular"),
                rs.getInt("break_minutes"),
                rs.getTime("scheduled_break_start") != null ? rs.getTime("scheduled_break_start").toLocalTime() : null,
                rs.getTime("scheduled_break_end") != null ? rs.getTime("scheduled_break_end").toLocalTime() : null,
                rs.getString("break_mode"), rs.getString("grace_mode"),
                (Integer) rs.getObject("in_window_minutes"),
                (Integer) rs.getObject("out_window_minutes"),
                (Integer) rs.getObject("late_grace_minutes"),
                (Integer) rs.getObject("early_leave_grace_minutes"),
                rs.getBoolean("is_active"), rs.getInt("version")
        );
    }
}
