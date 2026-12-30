package hris.hrms.attendance.repository;

import hris.hrms.attendance.domain.AttendanceModels.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Repository
public class AttendanceRepository {

    private final JdbcTemplate jdbcTemplate;

    public AttendanceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public void lockEmploymentForAttendance(long tenantId, long employmentId) {
        long lockKey = (tenantId * 131L) + employmentId;
        jdbcTemplate.queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class, lockKey);
    }

    public long insertGeofence(long tenantId, long siteId, BigDecimal lat, BigDecimal lng, int radiusM, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.site_geofence (tenant_id, site_id, latitude, longitude, radius_m, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, siteId, lat, lng, radiusM, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public List<SiteGeofenceRow> findActiveGeofencesBySite(long tenantId, long siteId) {
        return jdbcTemplate.query(
                "SELECT id, site_id, latitude, longitude, radius_m FROM hrms.site_geofence WHERE tenant_id = ? AND site_id = ? AND is_active = true",
                (rs, rowNum) -> new SiteGeofenceRow(
                        rs.getLong("id"), rs.getLong("site_id"),
                        rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"), rs.getInt("radius_m")
                ),
                tenantId, siteId
        );
    }

    public long insertQrDevice(long tenantId, long siteId, String code, String secretHash, int rotSec, long actorId, Instant now) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.qr_kiosk_device (tenant_id, site_id, device_code, secret_hash, rotation_seconds, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, siteId, code, secretHash, rotSec, Timestamp.from(now), actorId, Timestamp.from(now), actorId
        ));
    }

    public Optional<QrKioskDeviceRow> findQrDeviceById(long tenantId, long deviceId) {
        return jdbcTemplate.query(
                "SELECT id, site_id, device_code, secret_hash, rotation_seconds, status FROM hrms.qr_kiosk_device WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> new QrKioskDeviceRow(
                        rs.getLong("id"), rs.getLong("site_id"), rs.getString("device_code"),
                        rs.getString("secret_hash"), rs.getInt("rotation_seconds"), rs.getString("status")
                ),
                tenantId, deviceId
        ).stream().findFirst();
    }

    public int revokeQrDevice(long tenantId, long deviceId, long actorId, Instant now) {
        return jdbcTemplate.update(
                "UPDATE hrms.qr_kiosk_device SET status = 'REVOKED', updated_at = ?, updated_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ?",
                Timestamp.from(now), actorId, tenantId, deviceId
        );
    }

    public Optional<AttendanceLocationRuleRow> findLatestLocationRule(long tenantId, long employmentId) {
        return jdbcTemplate.query(
                "SELECT id, employment_id, validation_mode, require_qr, require_live_selfie FROM hrms.attendance_location_rule WHERE tenant_id = ? AND employment_id = ? AND is_active = true ORDER BY effective_date DESC LIMIT 1",
                (rs, rowNum) -> new AttendanceLocationRuleRow(
                        rs.getLong("id"), rs.getLong("employment_id"), rs.getString("validation_mode"),
                        rs.getBoolean("require_qr"), rs.getBoolean("require_live_selfie")
                ),
                tenantId, employmentId
        ).stream().findFirst();
    }

    public List<Long> findAllowedSitesForRule(long tenantId, long ruleId) {
        return jdbcTemplate.queryForList(
                "SELECT site_id FROM hrms.attendance_location_rule_site WHERE tenant_id = ? AND rule_id = ?",
                Long.class,
                tenantId, ruleId
        );
    }

    public Optional<AttendanceLogRow> findLatestPunch(long tenantId, long employmentId) {
        return jdbcTemplate.query(
                """
                SELECT id, tenant_id, employment_id, site_id, shift_work_date, direction, suggested_direction,
                       is_direction_overridden, method, punched_at, risk_flag
                FROM hrms.attendance_log
                WHERE tenant_id = ? AND employment_id = ?
                ORDER BY punched_at DESC, id DESC LIMIT 1
                """,
                (rs, rowNum) -> new AttendanceLogRow(
                        rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("employment_id"),
                        (Long) rs.getObject("site_id"), rs.getDate("shift_work_date").toLocalDate(),
                        rs.getString("direction"), rs.getString("suggested_direction"),
                        rs.getBoolean("is_direction_overridden"), rs.getString("method"),
                        rs.getTimestamp("punched_at").toInstant(), rs.getString("risk_flag")
                ),
                tenantId, employmentId
        ).stream().findFirst();
    }

    public long insertAttendanceLog(
            long tenantId, long employmentId, Long siteId, Long shiftAssignmentId, LocalDate shiftWorkDate,
            String direction, String suggestedDirection, boolean overridden, String overrideReason,
            String method, String extDeviceId, String verifMethod, Instant punchedAt, Instant serverReceivedAt,
            BigDecimal lat, BigDecimal lng, BigDecimal accuracyM, String ip, String ua,
            String riskFlag, Long selfieDocId, java.util.UUID idempotencyKey, long actorId
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.attendance_log (
                    tenant_id, employment_id, site_id, shift_assignment_id, shift_work_date,
                    direction, suggested_direction, is_direction_overridden, override_reason,
                    method, external_device_id, verification_method, punched_at, server_received_at,
                    latitude, longitude, gps_accuracy_m, ip_address, user_agent, risk_flag, selfie_doc_id, idempotency_key,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::inet, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, siteId, shiftAssignmentId, Date.valueOf(shiftWorkDate),
                direction, suggestedDirection, overridden, overrideReason,
                method, extDeviceId, verifMethod, Timestamp.from(punchedAt), Timestamp.from(serverReceivedAt),
                lat, lng, accuracyM, ip, ua, riskFlag, selfieDocId, idempotencyKey,
                Timestamp.from(serverReceivedAt), actorId, Timestamp.from(serverReceivedAt), actorId
        ));
    }

    public long insertBreakOut(long tenantId, long inLogId, long employmentId, LocalDate shiftWorkDate, Instant breakOutAt, long actorId) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.break_log (tenant_id, attendance_log_in_id, employment_id, shift_work_date, break_out_at, status, created_at, created_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, 'OPEN', ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, inLogId, employmentId, Date.valueOf(shiftWorkDate), Timestamp.from(breakOutAt),
                Timestamp.from(breakOutAt), actorId, Timestamp.from(breakOutAt), actorId
        ));
    }

    public int closeOpenBreak(long tenantId, long employmentId, LocalDate shiftWorkDate, Instant breakInAt, String status, long actorId) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.break_log
                SET break_in_at = ?, status = ?, updated_at = ?, updated_by = ?
                WHERE tenant_id = ? AND employment_id = ? AND shift_work_date = ? AND status = 'OPEN'
                """,
                breakInAt != null ? Timestamp.from(breakInAt) : null, status, Timestamp.from(breakInAt != null ? breakInAt : Instant.now()), actorId,
                tenantId, employmentId, Date.valueOf(shiftWorkDate)
        );
    }

    public List<BreakLogRow> findBreaksByDate(long tenantId, long employmentId, LocalDate shiftWorkDate) {
        return jdbcTemplate.query(
                "SELECT id, attendance_log_in_id, shift_work_date, break_out_at, break_in_at, status FROM hrms.break_log WHERE tenant_id = ? AND employment_id = ? AND shift_work_date = ? ORDER BY break_out_at ASC",
                (rs, rowNum) -> new BreakLogRow(
                        rs.getLong("id"), rs.getLong("attendance_log_in_id"), rs.getDate("shift_work_date").toLocalDate(),
                        rs.getTimestamp("break_out_at").toInstant(),
                        rs.getTimestamp("break_in_at") != null ? rs.getTimestamp("break_in_at").toInstant() : null,
                        rs.getString("status")
                ),
                tenantId, employmentId, Date.valueOf(shiftWorkDate)
        );
    }

    public void upsertAttendanceSummary(
            long tenantId, long employmentId, Long workCompanyId, Long siteId, LocalDate shiftWorkDate,
            String status, int lateMin, int earlyMin, int excessBreakMin, int netWorkMin, boolean missingOut,
            long actorId, Instant now
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO hrms.attendance_summary (
                    tenant_id, employment_id, work_company_id, site_id, shift_work_date,
                    status, late_minutes, early_leave_minutes, excess_break_minutes, net_work_minutes, is_missing_out,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (employment_id, shift_work_date, work_company_id)
                DO UPDATE SET status = EXCLUDED.status, late_minutes = EXCLUDED.late_minutes,
                              early_leave_minutes = EXCLUDED.early_leave_minutes, excess_break_minutes = EXCLUDED.excess_break_minutes,
                              net_work_minutes = EXCLUDED.net_work_minutes, is_missing_out = EXCLUDED.is_missing_out,
                              updated_at = EXCLUDED.updated_at, updated_by = EXCLUDED.updated_by
                """,
                tenantId, employmentId, workCompanyId, siteId, Date.valueOf(shiftWorkDate),
                status, lateMin, earlyMin, excessBreakMin, netWorkMin, missingOut,
                Timestamp.from(now), actorId, Timestamp.from(now), actorId
        );
    }

    public List<AttendanceSummaryRow> listSummaries(long tenantId, LocalDate from, LocalDate to, int limit, int offset) {
        return jdbcTemplate.query(
                "SELECT id, employment_id, work_company_id, site_id, shift_work_date, status, late_minutes, early_leave_minutes, excess_break_minutes, net_work_minutes, is_missing_out FROM hrms.attendance_summary WHERE tenant_id = ? AND shift_work_date BETWEEN ? AND ? ORDER BY shift_work_date DESC, id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> new AttendanceSummaryRow(
                        rs.getLong("id"), rs.getLong("employment_id"), (Long) rs.getObject("work_company_id"),
                        (Long) rs.getObject("site_id"), rs.getDate("shift_work_date").toLocalDate(),
                        rs.getString("status"), rs.getInt("late_minutes"), rs.getInt("early_leave_minutes"),
                        rs.getInt("excess_break_minutes"), rs.getInt("net_work_minutes"), rs.getBoolean("is_missing_out")
                ),
                tenantId, Date.valueOf(from), Date.valueOf(to), limit, offset
        );
    }

    public long insertCorrectionRequest(
            long tenantId, long employmentId, LocalDate shiftWorkDate, Instant reqIn, Instant reqOut,
            boolean backdate, Instant submittedAt, Instant slaDueAt, String reason, Long docId, long actorId
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.attendance_correction_request (
                    tenant_id, employment_id, shift_work_date, requested_in_at, requested_out_at,
                    status, is_backdate, submitted_at, sla_due_at, reason, attachment_doc_id,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, Date.valueOf(shiftWorkDate),
                reqIn != null ? Timestamp.from(reqIn) : null,
                reqOut != null ? Timestamp.from(reqOut) : null,
                backdate, Timestamp.from(submittedAt), slaDueAt != null ? Timestamp.from(slaDueAt) : null,
                reason, docId, Timestamp.from(submittedAt), actorId, Timestamp.from(submittedAt), actorId
        ));
    }

    public boolean existsWorkflowOvertimeOnDate(long tenantId, long employmentId, LocalDate workDate) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM hrms.overtime_entry WHERE tenant_id = ? AND employment_id = ? AND work_date = ? AND source = 'WORKFLOW' AND deleted_at IS NULL AND status <> 'REJECTED')",
                Boolean.class,
                tenantId, employmentId, Date.valueOf(workDate)
        );
        return Boolean.TRUE.equals(exists);
    }

    public long insertOvertimeEntry(
            long tenantId, long employmentId, LocalDate workDate, Instant startAt, Instant endAt,
            int minutes, String source, String status, boolean backdate, Instant submittedAt,
            String reason, Long docId, long actorId
    ) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.overtime_entry (
                    tenant_id, employment_id, work_date, start_at, end_at, minutes, source, status,
                    is_backdate, submitted_at, reason, attachment_doc_id,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, employmentId, Date.valueOf(workDate),
                startAt != null ? Timestamp.from(startAt) : null,
                endAt != null ? Timestamp.from(endAt) : null,
                minutes, source, status, backdate, Timestamp.from(submittedAt),
                reason, docId, Timestamp.from(submittedAt), actorId, Timestamp.from(submittedAt), actorId
        ));
    }

    public List<OvertimeEntryRow> listOvertimeEntries(long tenantId, LocalDate from, LocalDate to, int limit, int offset) {
        return jdbcTemplate.query(
                "SELECT id, employment_id, work_date, minutes, source, status, is_backdate, reason FROM hrms.overtime_entry WHERE tenant_id = ? AND work_date BETWEEN ? AND ? AND deleted_at IS NULL ORDER BY work_date DESC, id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> new OvertimeEntryRow(
                        rs.getLong("id"), rs.getLong("employment_id"), rs.getDate("work_date").toLocalDate(),
                        rs.getInt("minutes"), rs.getString("source"), rs.getString("status"),
                        rs.getBoolean("is_backdate"), rs.getString("reason")
                ),
                tenantId, Date.valueOf(from), Date.valueOf(to), limit, offset
        );
    }

    public Optional<String> findSiteTimezone(long tenantId, long siteId) {
        return jdbcTemplate.query(
                "SELECT timezone FROM hrms.site WHERE tenant_id = ? AND id = ?",
                (rs, rowNum) -> rs.getString("timezone"),
                tenantId, siteId
        ).stream().findFirst();
    }
}
