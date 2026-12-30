package hris.hrms.dashboard.repository;

import hris.hrms.dashboard.dto.DashboardDtos.HighlightItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Repository
public class DashboardRepository {

    private final JdbcTemplate jdbcTemplate;

    public DashboardRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    // --- SYSTEM_ADMIN / HR_ADMIN ---

    public Map<String, Long> countEmploymentsByStatus(long tenantId, Long companyId) {
        Map<String, Long> counts = new LinkedHashMap<>();
        jdbcTemplate.query("""
                SELECT employment_status, COUNT(*) AS cnt
                FROM hrms.employment
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR employer_company_id = ?::bigint)
                GROUP BY employment_status
                """, rs -> {
            counts.put(rs.getString("employment_status"), rs.getLong("cnt"));
        }, tenantId, companyId, companyId);
        return counts;
    }

    public long countPendingOrOverdueLeaves(long tenantId, Long companyId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.leave_request lr
                JOIN hrms.employment e ON e.id = lr.employment_id AND e.tenant_id = lr.tenant_id
                WHERE lr.tenant_id = ?
                  AND (?::bigint IS NULL OR e.employer_company_id = ?::bigint)
                  AND lr.status IN ('PENDING', 'OVERDUE')
                """, Long.class, tenantId, companyId, companyId);
        return cnt != null ? cnt : 0L;
    }

    public long countActiveOnboardingCases(long tenantId, Long companyId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.onboarding_case
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id = ?::bigint)
                  AND status = 'IN_PROGRESS'
                """, Long.class, tenantId, companyId, companyId);
        return cnt != null ? cnt : 0L;
    }

    public long countActiveExitCases(long tenantId, Long companyId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.exit_case
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id = ?::bigint)
                  AND status IN ('OPEN', 'CLEARANCE_IN_PROGRESS', 'READY_TO_CLOSE')
                """, Long.class, tenantId, companyId, companyId);
        return cnt != null ? cnt : 0L;
    }

    public long countPendingInvitations(long tenantId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.user_invitation
                WHERE tenant_id = ? AND status = 'PENDING'
                """, Long.class, tenantId);
        return cnt != null ? cnt : 0L;
    }

    public List<HighlightItem> findAdminLeaveHighlights(long tenantId, Long companyId) {
        return jdbcTemplate.query("""
                SELECT p.full_name, lt.name AS leave_name, lr.start_date, lr.status
                FROM hrms.leave_request lr
                JOIN hrms.employment e ON e.id = lr.employment_id AND e.tenant_id = lr.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                JOIN hrms.leave_type lt ON lt.id = lr.leave_type_id AND lt.tenant_id = lr.tenant_id
                WHERE lr.tenant_id = ?
                  AND (?::bigint IS NULL OR e.employer_company_id = ?::bigint)
                  AND lr.status IN ('PENDING', 'OVERDUE')
                ORDER BY lr.id DESC
                LIMIT 5
                """, (rs, i) -> new HighlightItem(
                rs.getString("full_name") + " — " + rs.getString("leave_name"),
                "Mulai " + rs.getDate("start_date").toLocalDate(),
                rs.getString("status"),
                "leave"
        ), tenantId, companyId, companyId);
    }

    // --- PAYROLL_OFFICER ---

    public Optional<String> findLatestPayrollPeriodSummary(long tenantId, Long companyId) {
        List<String> rows = jdbcTemplate.query("""
                SELECT period_code || ' (' || status || ')' AS summary
                FROM hrms.payroll_period
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id = ?::bigint)
                ORDER BY period_year DESC, period_month DESC, period_seq DESC, id DESC
                LIMIT 1
                """, (rs, i) -> rs.getString("summary"), tenantId, companyId, companyId);
        return rows.stream().findFirst();
    }

    public Map<String, Long> countPayrollRunsByStatus(long tenantId, Long companyId) {
        Map<String, Long> counts = new LinkedHashMap<>();
        jdbcTemplate.query("""
                SELECT status, COUNT(*) AS cnt
                FROM hrms.payroll_run
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id = ?::bigint)
                GROUP BY status
                """, rs -> {
            counts.put(rs.getString("status"), rs.getLong("cnt"));
        }, tenantId, companyId, companyId);
        return counts;
    }

    public long countPublishedPayrollRuns(long tenantId, Long companyId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.payroll_run
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id = ?::bigint)
                  AND published_at IS NOT NULL
                """, Long.class, tenantId, companyId, companyId);
        return cnt != null ? cnt : 0L;
    }

    public long countActiveEmployeesInPayGroups(long tenantId, Long companyId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.employment e
                JOIN hrms.pay_group pg ON pg.id = e.pay_group_id AND pg.tenant_id = e.tenant_id
                WHERE e.tenant_id = ?
                  AND (?::bigint IS NULL OR e.employer_company_id = ?::bigint)
                  AND e.employment_status IN ('ACTIVE', 'BENCH')
                  AND pg.is_active = true
                """, Long.class, tenantId, companyId, companyId);
        return cnt != null ? cnt : 0L;
    }

    public List<HighlightItem> findRecentPayrollRuns(long tenantId, Long companyId) {
        return jdbcTemplate.query("""
                SELECT run_code, run_type, employee_count, status
                FROM hrms.payroll_run
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id = ?::bigint)
                ORDER BY id DESC
                LIMIT 5
                """, (rs, i) -> new HighlightItem(
                rs.getString("run_code") + " (" + rs.getString("run_type") + ")",
                rs.getInt("employee_count") + " karyawan",
                rs.getString("status"),
                "payroll"
        ), tenantId, companyId, companyId);
    }

    // --- AUDITOR ---

    public long countAuditEventsSince(long tenantId, Long companyId, Instant since) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.audit_log
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id IS NULL OR company_id = ?::bigint)
                  AND occurred_at >= ?
                """, Long.class, tenantId, companyId, companyId, Timestamp.from(since));
        return cnt != null ? cnt : 0L;
    }

    public long countSensitiveAuditEventsSince(long tenantId, Long companyId, Instant since) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.audit_log
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id IS NULL OR company_id = ?::bigint)
                  AND occurred_at >= ?
                  AND (action ILIKE '%UNMASK%' OR action ILIKE '%EXPORT%' OR action ILIKE '%OVERRIDE%' OR action ILIKE '%REOPEN%')
                """, Long.class, tenantId, companyId, companyId, Timestamp.from(since));
        return cnt != null ? cnt : 0L;
    }

    public List<HighlightItem> findRecentAuditHighlights(long tenantId, Long companyId) {
        return jdbcTemplate.query("""
                SELECT action, entity_type, occurred_at
                FROM hrms.audit_log
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id IS NULL OR company_id = ?::bigint)
                ORDER BY occurred_at DESC
                LIMIT 5
                """, (rs, i) -> new HighlightItem(
                rs.getString("action"),
                "Entitas: " + rs.getString("entity_type") + " • " + rs.getTimestamp("occurred_at").toInstant(),
                "LOGGED",
                "auditLog"
        ), tenantId, companyId, companyId);
    }

    // --- MANAGER / UNIT_PIC ---

    public Optional<Long> findActorUnitId(long tenantId, long userId) {
        List<Long> unitIds = jdbcTemplate.query("""
                SELECT scope_unit_id
                FROM hrms.role_assignment
                WHERE tenant_id = ? AND user_account_id = ? AND is_active = true AND scope_unit_id IS NOT NULL
                ORDER BY id ASC
                LIMIT 1
                """, (rs, i) -> rs.getLong("scope_unit_id"), tenantId, userId);
        if (!unitIds.isEmpty()) {
            return Optional.of(unitIds.getFirst());
        }
        List<Long> assignUnits = jdbcTemplate.query("""
                SELECT a.unit_id
                FROM hrms.user_account ua
                JOIN hrms.employment e ON e.person_id = ua.person_id AND e.tenant_id = ua.tenant_id
                JOIN hrms.assignment a ON a.employment_id = e.id AND a.tenant_id = e.tenant_id
                WHERE ua.tenant_id = ? AND ua.id = ? AND a.is_primary = true AND a.status IN ('ACTIVE', 'BENCH') AND a.unit_id IS NOT NULL
                ORDER BY a.id DESC
                LIMIT 1
                """, (rs, i) -> rs.getLong("unit_id"), tenantId, userId);
        return assignUnits.stream().findFirst();
    }

    public long countUnitTeamMembers(long tenantId, Long companyId, Long unitId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT a.employment_id)
                FROM hrms.assignment a
                WHERE a.tenant_id = ?
                  AND (?::bigint IS NULL OR a.work_company_id = ?::bigint)
                  AND (?::bigint IS NULL OR a.unit_id = ?::bigint)
                  AND a.is_primary = true AND a.status IN ('ACTIVE', 'BENCH')
                """, Long.class, tenantId, companyId, companyId, unitId, unitId);
        return cnt != null ? cnt : 0L;
    }

    public long countPendingApprovalsForUser(long tenantId, long userId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.approval_step
                WHERE tenant_id = ? AND assigned_approver_user_id = ? AND status = 'PENDING'
                """, Long.class, tenantId, userId);
        return cnt != null ? cnt : 0L;
    }

    public long countPendingOnboardingTasksByUnit(long tenantId, Long unitId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.onboarding_task
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR pic_unit_id = ?::bigint)
                  AND status IN ('PENDING', 'IN_PROGRESS')
                """, Long.class, tenantId, unitId, unitId);
        return cnt != null ? cnt : 0L;
    }

    public long countPendingExitItemsByUnit(long tenantId, Long unitId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.exit_clearance_item
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR pic_unit_id = ?::bigint)
                  AND status = 'PENDING'
                """, Long.class, tenantId, unitId, unitId);
        return cnt != null ? cnt : 0L;
    }

    public List<HighlightItem> findUnitPendingTaskHighlights(long tenantId, Long unitId) {
        return jdbcTemplate.query("""
                SELECT ot.task_name, p.full_name, ot.status
                FROM hrms.onboarding_task ot
                JOIN hrms.onboarding_case oc ON oc.id = ot.case_id AND oc.tenant_id = ot.tenant_id
                JOIN hrms.employment e ON e.id = oc.employment_id AND e.tenant_id = oc.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE ot.tenant_id = ?
                  AND (?::bigint IS NULL OR ot.pic_unit_id = ?::bigint)
                  AND ot.status IN ('PENDING', 'IN_PROGRESS')
                ORDER BY ot.id DESC
                LIMIT 5
                """, (rs, i) -> new HighlightItem(
                rs.getString("task_name"),
                "Karyawan: " + rs.getString("full_name"),
                rs.getString("status"),
                "onboarding"
        ), tenantId, unitId, unitId);
    }

    // --- CLIENT_SUPERVISOR (Strict non-PII, non-salary, non-SP) ---

    public long countClientPlacements(long tenantId, Long workCompanyId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT employment_id)
                FROM hrms.assignment
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR work_company_id = ?::bigint)
                  AND is_primary = true AND status IN ('ACTIVE', 'BENCH')
                """, Long.class, tenantId, workCompanyId, workCompanyId);
        return cnt != null ? cnt : 0L;
    }

    public long countActiveClientShifts(long tenantId, Long workCompanyId, LocalDate today) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.shift_assignment sa
                JOIN hrms.assignment a ON a.employment_id = sa.employment_id AND a.tenant_id = sa.tenant_id
                WHERE sa.tenant_id = ?
                  AND (?::bigint IS NULL OR a.work_company_id = ?::bigint)
                  AND a.is_primary = true AND a.status IN ('ACTIVE', 'BENCH')
                  AND sa.deleted_at IS NULL AND sa.work_date >= ?
                """, Long.class, tenantId, workCompanyId, workCompanyId, Date.valueOf(today));
        return cnt != null ? cnt : 0L;
    }

    public long countPendingClientClearanceItems(long tenantId, Long workCompanyId) {
        Long cnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.exit_clearance_item eci
                JOIN hrms.exit_case ec ON ec.id = eci.exit_case_id AND ec.tenant_id = eci.tenant_id
                JOIN hrms.assignment a ON a.employment_id = ec.employment_id AND a.tenant_id = ec.tenant_id
                WHERE eci.tenant_id = ?
                  AND eci.is_client_clearance = true
                  AND eci.status = 'PENDING'
                  AND (?::bigint IS NULL OR a.work_company_id = ?::bigint)
                  AND a.is_primary = true
                """, Long.class, tenantId, workCompanyId, workCompanyId);
        return cnt != null ? cnt : 0L;
    }

    public List<HighlightItem> findClientPlacementHighlights(long tenantId, Long workCompanyId) {
        return jdbcTemplate.query("""
                SELECT p.full_name, COALESCE(s.name, '-') AS site_name, a.status
                FROM hrms.assignment a
                JOIN hrms.employment e ON e.id = a.employment_id AND e.tenant_id = a.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                LEFT JOIN hrms.site s ON s.id = a.site_id AND s.tenant_id = a.tenant_id
                WHERE a.tenant_id = ?
                  AND (?::bigint IS NULL OR a.work_company_id = ?::bigint)
                  AND a.is_primary = true AND a.status IN ('ACTIVE', 'BENCH')
                ORDER BY a.id DESC
                LIMIT 5
                """, (rs, i) -> new HighlightItem(
                rs.getString("full_name"),
                "Lokasi: " + rs.getString("site_name"),
                rs.getString("status"),
                "shift"
        ), tenantId, workCompanyId, workCompanyId);
    }

    // --- EMPLOYEE ---

    public Optional<Long> findOwnActiveEmploymentId(long tenantId, long userId) {
        List<Long> ids = jdbcTemplate.query("""
                SELECT e.id
                FROM hrms.user_account ua
                JOIN hrms.employment e ON e.person_id = ua.person_id AND e.tenant_id = ua.tenant_id
                WHERE ua.tenant_id = ? AND ua.id = ? AND e.employment_status IN ('ACTIVE', 'BENCH')
                ORDER BY e.id DESC
                LIMIT 1
                """, (rs, i) -> rs.getLong("id"), tenantId, userId);
        return ids.stream().findFirst();
    }

    public BigDecimal sumAvailableLeaveBalance(long tenantId, long employmentId, int year) {
        BigDecimal val = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(entitled + carried_forward - used - reserved), 0)
                FROM hrms.leave_balance
                WHERE tenant_id = ? AND employment_id = ? AND period_year = ?
                """, BigDecimal.class, tenantId, employmentId, year);
        return val != null ? val : BigDecimal.ZERO;
    }

    public Optional<String> findNextShiftSummary(long tenantId, long employmentId, LocalDate today) {
        List<String> rows = jdbcTemplate.query("""
                SELECT sa.work_date || ' — ' || COALESCE(sh.name, CASE WHEN sa.is_day_off THEN 'Libur' ELSE 'Shift' END) AS summary
                FROM hrms.shift_assignment sa
                LEFT JOIN hrms.shift sh ON sh.id = sa.shift_id AND sh.tenant_id = sa.tenant_id
                WHERE sa.tenant_id = ? AND sa.employment_id = ? AND sa.deleted_at IS NULL AND sa.work_date >= ?
                ORDER BY sa.work_date ASC
                LIMIT 1
                """, (rs, i) -> rs.getString("summary"), tenantId, employmentId, Date.valueOf(today));
        return rows.stream().findFirst();
    }

    public Optional<String> findTodayAttendanceStatus(long tenantId, long employmentId, LocalDate today) {
        List<String> rows = jdbcTemplate.query("""
                SELECT direction
                FROM hrms.attendance_log
                WHERE tenant_id = ? AND employment_id = ? AND shift_work_date = ?
                ORDER BY id DESC
                LIMIT 1
                """, (rs, i) -> rs.getString("direction"), tenantId, employmentId, Date.valueOf(today));
        return rows.stream().findFirst();
    }

    public List<HighlightItem> findOwnRecentLeaves(long tenantId, long employmentId) {
        return jdbcTemplate.query("""
                SELECT lt.name AS leave_name, lr.start_date, lr.end_date, lr.status
                FROM hrms.leave_request lr
                JOIN hrms.leave_type lt ON lt.id = lr.leave_type_id AND lt.tenant_id = lr.tenant_id
                WHERE lr.tenant_id = ? AND lr.employment_id = ?
                ORDER BY lr.id DESC
                LIMIT 5
                """, (rs, i) -> new HighlightItem(
                rs.getString("leave_name"),
                rs.getDate("start_date").toLocalDate() + " s/d " + rs.getDate("end_date").toLocalDate(),
                rs.getString("status"),
                "leave"
        ), tenantId, employmentId);
    }
}
