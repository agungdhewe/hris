package hris.hrms.payroll.repository;

import hris.hrms.payroll.domain.PayrollModels.*;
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
import java.util.Set;
import java.util.stream.Collectors;

@Repository
public class PayrollRepository {

    private final JdbcTemplate jdbcTemplate;

    public PayrollRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record EmploymentPayrollCandidate(
            long employmentId,
            long personId,
            long employerCompanyId,
            String employeeCode,
            String fullName,
            String employmentStatus,
            LocalDate joinDate,
            LocalDate endDate,
            String taxCategory,
            String taxMethod,
            String ptkpStatus,
            Long siteId,
            String email
    ) {
    }

    public record PriorTaxStats(BigDecimal grossSum, BigDecimal taxSum) {
    }

    public record BankExportRow(
            long employmentId,
            String employeeCode,
            String employeeName,
            String bankCode,
            String accountHolderName,
            String accountNumberMasked,
            BigDecimal netPay
    ) {
    }

    private static final RowMapper<PayrollPeriodRow> PERIOD_MAPPER = (rs, i) -> new PayrollPeriodRow(
            rs.getLong("id"),
            rs.getLong("tenant_id"),
            rs.getLong("company_id"),
            rs.getLong("pay_group_id"),
            rs.getInt("period_year"),
            rs.getInt("period_month"),
            rs.getInt("period_seq"),
            rs.getString("period_code"),
            rs.getDate("attendance_start").toLocalDate(),
            rs.getDate("attendance_cutoff").toLocalDate(),
            rs.getDate("pay_period_start").toLocalDate(),
            rs.getDate("pay_period_end").toLocalDate(),
            rs.getDate("pay_date").toLocalDate(),
            rs.getString("status"),
            rs.getTimestamp("created_at").toInstant()
    );

    private static final RowMapper<PayrollRunRow> RUN_MAPPER = (rs, i) -> {
        Timestamp publishedAt = rs.getTimestamp("published_at");
        Timestamp scheduledAt = rs.getTimestamp("scheduled_publish_at");
        Timestamp reopenedAt = rs.getTimestamp("reopened_at");
        return new PayrollRunRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("company_id"),
                rs.getLong("pay_group_id"),
                rs.getLong("payroll_period_id"),
                rs.getString("run_type"),
                rs.getString("run_code"),
                rs.getString("status"),
                rs.getBigDecimal("total_gross"),
                rs.getBigDecimal("total_deduction"),
                rs.getBigDecimal("total_net"),
                rs.getInt("employee_count"),
                rs.getString("publish_mode"),
                publishedAt != null ? publishedAt.toInstant() : null,
                scheduledAt != null ? scheduledAt.toInstant() : null,
                rs.getString("reopen_reason"),
                reopenedAt != null ? reopenedAt.toInstant() : null,
                rs.getTimestamp("created_at").toInstant()
        );
    };

    private static final RowMapper<PayrollRunEmployeeRow> RUN_EMP_MAPPER = (rs, i) -> new PayrollRunEmployeeRow(
            rs.getLong("id"),
            rs.getLong("tenant_id"),
            rs.getLong("payroll_run_id"),
            rs.getLong("employment_id"),
            rs.getString("employee_code"),
            rs.getString("employee_name"),
            rs.getBigDecimal("gross_pay"),
            rs.getBigDecimal("taxable_gross"),
            rs.getBigDecimal("pph21_amount"),
            rs.getBigDecimal("bpjs_employee_total"),
            rs.getBigDecimal("bpjs_employer_total"),
            rs.getBigDecimal("total_deduction"),
            rs.getBigDecimal("net_pay"),
            rs.getBigDecimal("carry_forward_deduction"),
            rs.getBoolean("is_final_payroll"),
            rs.getBoolean("exit_override_used")
    );

    private static final RowMapper<PayrollLineRow> LINE_MAPPER = (rs, i) -> new PayrollLineRow(
            rs.getLong("id"),
            rs.getLong("tenant_id"),
            rs.getLong("payroll_run_id"),
            rs.getLong("employment_id"),
            rs.getObject("payroll_component_id", Long.class),
            rs.getString("component_code"),
            rs.getString("component_name"),
            rs.getString("component_category"),
            rs.getBigDecimal("amount"),
            rs.getBigDecimal("carry_forward_amount"),
            rs.getObject("reference_period_id", Long.class),
            rs.getString("notes")
    );

    private static final RowMapper<PayrollRunSnapshotRow> SNAPSHOT_MAPPER = (rs, i) -> new PayrollRunSnapshotRow(
            rs.getLong("id"),
            rs.getLong("tenant_id"),
            rs.getLong("payroll_run_id"),
            rs.getLong("employment_id"),
            rs.getObject("site_id", Long.class),
            rs.getLong("tax_office_id"),
            rs.getString("ptkp_status"),
            rs.getString("tax_category"),
            rs.getString("tax_method"),
            rs.getString("snapshot_json")
    );

    private static final RowMapper<PayrollAdjustmentRow> ADJ_MAPPER = (rs, i) -> new PayrollAdjustmentRow(
            rs.getLong("id"),
            rs.getLong("tenant_id"),
            rs.getLong("employment_id"),
            rs.getLong("reference_period_id"),
            rs.getObject("target_run_id", Long.class),
            rs.getLong("payroll_component_id"),
            rs.getBigDecimal("amount"),
            rs.getString("reason"),
            rs.getString("status"),
            rs.getObject("approved_by", Long.class),
            rs.getTimestamp("created_at").toInstant()
    );

    public Set<LocalDate> findHolidaysInRange(long tenantId, long companyId, LocalDate from, LocalDate to) {
        return jdbcTemplate.query("""
                SELECT holiday_date FROM hrms.holiday_calendar
                WHERE tenant_id = ? AND (company_id IS NULL OR company_id = ?)
                  AND holiday_date BETWEEN ? AND ?
                """, (rs, i) -> rs.getDate("holiday_date").toLocalDate(),
                tenantId, companyId, Date.valueOf(from), Date.valueOf(to))
                .stream().collect(Collectors.toSet());
    }

    public long insertPeriod(
            long tenantId, long companyId, long payGroupId, int year, int month, int seq, String periodCode,
            LocalDate attStart, LocalDate attCutoff, LocalDate payStart, LocalDate payEnd, LocalDate payDate, long actorId
    ) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.payroll_period
                    (tenant_id, company_id, pay_group_id, period_year, period_month, period_seq, period_code,
                     attendance_start, attendance_cutoff, pay_period_start, pay_period_end, pay_date, status, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setLong(2, companyId);
            ps.setLong(3, payGroupId);
            ps.setInt(4, year);
            ps.setInt(5, month);
            ps.setInt(6, seq);
            ps.setString(7, periodCode);
            ps.setDate(8, Date.valueOf(attStart));
            ps.setDate(9, Date.valueOf(attCutoff));
            ps.setDate(10, Date.valueOf(payStart));
            ps.setDate(11, Date.valueOf(payEnd));
            ps.setDate(12, Date.valueOf(payDate));
            ps.setLong(13, actorId);
            ps.setLong(14, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public Optional<PayrollPeriodRow> findPeriodById(long tenantId, long periodId) {
        List<PayrollPeriodRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, pay_group_id, period_year, period_month, period_seq, period_code,
                       attendance_start, attendance_cutoff, pay_period_start, pay_period_end, pay_date, status, created_at
                FROM hrms.payroll_period
                WHERE tenant_id = ? AND id = ?
                """, PERIOD_MAPPER, tenantId, periodId);
        return rows.stream().findFirst();
    }

    public Optional<PayrollPeriodRow> lockPeriodForUpdate(long tenantId, long periodId) {
        List<PayrollPeriodRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, pay_group_id, period_year, period_month, period_seq, period_code,
                       attendance_start, attendance_cutoff, pay_period_start, pay_period_end, pay_date, status, created_at
                FROM hrms.payroll_period
                WHERE tenant_id = ? AND id = ?
                FOR UPDATE
                """, PERIOD_MAPPER, tenantId, periodId);
        return rows.stream().findFirst();
    }

    public List<PayrollPeriodRow> listPeriods(long tenantId, Long companyId, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, pay_group_id, period_year, period_month, period_seq, period_code,
                       attendance_start, attendance_cutoff, pay_period_start, pay_period_end, pay_date, status, created_at
                FROM hrms.payroll_period
                WHERE tenant_id = ? AND (?::bigint IS NULL OR company_id = ?::bigint)
                ORDER BY period_year DESC, period_month DESC, period_seq DESC, id DESC
                LIMIT ? OFFSET ?
                """, PERIOD_MAPPER, tenantId, companyId, companyId, limit, offset);
    }

    public void updatePeriodStatus(long tenantId, long periodId, String status, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.payroll_period
                SET status = ?, updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, status, actorId, tenantId, periodId);
    }

    public boolean existsActiveRegularRun(long tenantId, long companyId, long payGroupId, long periodId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM hrms.payroll_run
                WHERE tenant_id = ? AND company_id = ? AND pay_group_id = ? AND payroll_period_id = ?
                  AND run_type = 'REGULAR' AND status <> 'CANCELLED'
                """, Integer.class, tenantId, companyId, payGroupId, periodId);
        return count != null && count > 0;
    }

    public long insertRun(
            long tenantId, long companyId, long payGroupId, long periodId, String runType, String runCode,
            String publishMode, Instant scheduledPublishAt, long actorId
    ) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.payroll_run
                    (tenant_id, company_id, pay_group_id, payroll_period_id, run_type, run_code,
                     status, publish_mode, scheduled_publish_at, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setLong(2, companyId);
            ps.setLong(3, payGroupId);
            ps.setLong(4, periodId);
            ps.setString(5, runType);
            ps.setString(6, runCode);
            ps.setString(7, publishMode);
            if (scheduledPublishAt != null) ps.setTimestamp(8, Timestamp.from(scheduledPublishAt));
            else ps.setNull(8, java.sql.Types.TIMESTAMP);
            ps.setLong(9, actorId);
            ps.setLong(10, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public Optional<PayrollRunRow> findRunById(long tenantId, long runId) {
        List<PayrollRunRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, pay_group_id, payroll_period_id, run_type, run_code, status,
                       total_gross, total_deduction, total_net, employee_count, publish_mode, published_at,
                       scheduled_publish_at, reopen_reason, reopened_at, created_at
                FROM hrms.payroll_run
                WHERE tenant_id = ? AND id = ?
                """, RUN_MAPPER, tenantId, runId);
        return rows.stream().findFirst();
    }

    public List<PayrollRunRow> listRuns(long tenantId, Long companyId, Long periodId, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, pay_group_id, payroll_period_id, run_type, run_code, status,
                       total_gross, total_deduction, total_net, employee_count, publish_mode, published_at,
                       scheduled_publish_at, reopen_reason, reopened_at, created_at
                FROM hrms.payroll_run
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id = ?::bigint)
                  AND (?::bigint IS NULL OR payroll_period_id = ?::bigint)
                ORDER BY id DESC
                LIMIT ? OFFSET ?
                """, RUN_MAPPER, tenantId, companyId, companyId, periodId, periodId, limit, offset);
    }

    public List<PayrollRunRow> findDueScheduledPublishRuns(long tenantId, Instant now) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, pay_group_id, payroll_period_id, run_type, run_code, status,
                       total_gross, total_deduction, total_net, employee_count, publish_mode, published_at,
                       scheduled_publish_at, reopen_reason, reopened_at, created_at
                FROM hrms.payroll_run
                WHERE tenant_id = ? AND status IN ('PAID', 'CLOSED')
                  AND published_at IS NULL AND scheduled_publish_at IS NOT NULL AND scheduled_publish_at <= ?
                ORDER BY id
                """, RUN_MAPPER, tenantId, Timestamp.from(now));
    }

    public void clearRunCalculation(long tenantId, long runId) {
        jdbcTemplate.update("DELETE FROM hrms.payroll_line WHERE tenant_id = ? AND payroll_run_id = ?", tenantId, runId);
        jdbcTemplate.update("DELETE FROM hrms.payroll_run_snapshot WHERE tenant_id = ? AND payroll_run_id = ?", tenantId, runId);
        jdbcTemplate.update("DELETE FROM hrms.payroll_run_employee WHERE tenant_id = ? AND payroll_run_id = ?", tenantId, runId);
    }

    public List<EmploymentPayrollCandidate> findCandidates(
            long tenantId, long companyId, long payGroupId, LocalDate periodStart, LocalDate periodEnd, List<Long> filterIds
    ) {
        List<EmploymentPayrollCandidate> all = jdbcTemplate.query("""
                SELECT e.id AS employment_id, e.person_id, e.employer_company_id, e.employee_code,
                       p.full_name, e.employment_status, e.join_date, e.end_date,
                       COALESCE(e.tax_category, 'PERMANENT') AS tax_category,
                       COALESCE(e.tax_method, 'GROSS') AS tax_method,
                       COALESCE(e.ptkp_status, 'TK/0') AS ptkp_status,
                       (SELECT a.site_id FROM hrms.assignment a
                        WHERE a.tenant_id = e.tenant_id AND a.employment_id = e.id AND a.is_primary = true
                          AND a.valid_from <= ? AND (a.valid_to IS NULL OR a.valid_to >= ?)
                        ORDER BY a.valid_from DESC LIMIT 1) AS site_id,
                       p.personal_email AS email
                FROM hrms.employment e
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE e.tenant_id = ? AND e.employer_company_id = ? AND e.pay_group_id = ?
                  AND e.join_date <= ?
                  AND (e.end_date IS NULL OR e.end_date >= ?)
                ORDER BY e.id
                """, (rs, i) -> {
            Date ed = rs.getDate("end_date");
            return new EmploymentPayrollCandidate(
                    rs.getLong("employment_id"),
                    rs.getLong("person_id"),
                    rs.getLong("employer_company_id"),
                    rs.getString("employee_code"),
                    rs.getString("full_name"),
                    rs.getString("employment_status"),
                    rs.getDate("join_date").toLocalDate(),
                    ed != null ? ed.toLocalDate() : null,
                    rs.getString("tax_category"),
                    rs.getString("tax_method"),
                    rs.getString("ptkp_status"),
                    rs.getObject("site_id", Long.class),
                    rs.getString("email")
            );
        }, Date.valueOf(periodEnd), Date.valueOf(periodStart), tenantId, companyId, payGroupId,
                Date.valueOf(periodEnd), Date.valueOf(periodStart));

        if (filterIds == null || filterIds.isEmpty()) {
            return all;
        }
        Set<Long> allowed = Set.copyOf(filterIds);
        return all.stream().filter(c -> allowed.contains(c.employmentId())).toList();
    }

    public long resolveTaxOfficeId(long tenantId, long employerCompanyId, Long siteId) {
        if (siteId != null) {
            List<Long> siteTaxOffices = jdbcTemplate.query("""
                    SELECT tax_office_id FROM hrms.site
                    WHERE tenant_id = ? AND id = ? AND tax_office_id IS NOT NULL
                    """, (rs, i) -> rs.getLong("tax_office_id"), tenantId, siteId);
            if (!siteTaxOffices.isEmpty()) {
                return siteTaxOffices.getFirst();
            }
        }
        List<Long> hoTaxOffices = jdbcTemplate.query("""
                SELECT tax_office_id FROM hrms.site
                WHERE tenant_id = ? AND company_id = ? AND tax_office_id IS NOT NULL
                ORDER BY is_head_office DESC, id ASC
                LIMIT 1
                """, (rs, i) -> rs.getLong("tax_office_id"), tenantId, employerCompanyId);
        if (!hoTaxOffices.isEmpty()) {
            return hoTaxOffices.getFirst();
        }
        List<Long> companyTaxOffices = jdbcTemplate.query("""
                SELECT id FROM hrms.tax_office
                WHERE tenant_id = ? AND company_id = ? AND is_active = true
                ORDER BY id ASC
                LIMIT 1
                """, (rs, i) -> rs.getLong("id"), tenantId, employerCompanyId);
        if (!companyTaxOffices.isEmpty()) {
            return companyTaxOffices.getFirst();
        }
        throw new IllegalStateException("tax_office tidak ditemukan untuk companyId=" + employerCompanyId);
    }

    public PriorTaxStats findPriorSameMonthTaxStats(long tenantId, long employmentId, int year, int month, long excludeRunId) {
        return jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(pre.taxable_gross), 0) AS gross_sum,
                       COALESCE(SUM(pre.pph21_amount), 0) AS tax_sum
                FROM hrms.payroll_run_employee pre
                JOIN hrms.payroll_run pr ON pr.id = pre.payroll_run_id AND pr.tenant_id = pre.tenant_id
                JOIN hrms.payroll_period pp ON pp.id = pr.payroll_period_id AND pp.tenant_id = pr.tenant_id
                WHERE pre.tenant_id = ? AND pre.employment_id = ?
                  AND pp.period_year = ? AND pp.period_month = ?
                  AND pr.status <> 'CANCELLED' AND pr.id <> ?
                """, (rs, i) -> new PriorTaxStats(rs.getBigDecimal("gross_sum"), rs.getBigDecimal("tax_sum")),
                tenantId, employmentId, year, month, excludeRunId);
    }

    public PriorTaxStats findYtdTaxStats(long tenantId, long employmentId, int year, int upToMonth, long excludeRunId) {
        return jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(pre.taxable_gross), 0) AS gross_sum,
                       COALESCE(SUM(pre.pph21_amount), 0) AS tax_sum
                FROM hrms.payroll_run_employee pre
                JOIN hrms.payroll_run pr ON pr.id = pre.payroll_run_id AND pr.tenant_id = pre.tenant_id
                JOIN hrms.payroll_period pp ON pp.id = pr.payroll_period_id AND pp.tenant_id = pr.tenant_id
                WHERE pre.tenant_id = ? AND pre.employment_id = ?
                  AND pp.period_year = ? AND pp.period_month <= ?
                  AND pr.status <> 'CANCELLED' AND pr.id <> ?
                """, (rs, i) -> new PriorTaxStats(rs.getBigDecimal("gross_sum"), rs.getBigDecimal("tax_sum")),
                tenantId, employmentId, year, upToMonth, excludeRunId);
    }

    public BigDecimal sumApprovedOvertimeMinutes(long tenantId, long employmentId, LocalDate start, LocalDate end) {
        BigDecimal mins = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(duration_minutes), 0)
                FROM hrms.overtime_entry
                WHERE tenant_id = ? AND employment_id = ? AND overtime_date BETWEEN ? AND ?
                  AND status = 'APPROVED'
                """, BigDecimal.class, tenantId, employmentId, Date.valueOf(start), Date.valueOf(end));
        return mins != null ? mins : BigDecimal.ZERO;
    }

    public List<PayrollAdjustmentRow> findApprovedPendingAdjustments(long tenantId, long employmentId, long targetRunId) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, employment_id, reference_period_id, target_run_id,
                       payroll_component_id, amount, reason, status, approved_by, created_at
                FROM hrms.payroll_adjustment
                WHERE tenant_id = ? AND employment_id = ? AND status = 'APPROVED'
                  AND (target_run_id IS NULL OR target_run_id = ?)
                ORDER BY id ASC
                """, ADJ_MAPPER, tenantId, employmentId, targetRunId);
    }

    public void markAdjustmentApplied(long tenantId, long adjId, long targetRunId, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.payroll_adjustment
                SET status = 'APPLIED', target_run_id = ?, updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, targetRunId, actorId, tenantId, adjId);
    }

    public void insertRunEmployee(
            long tenantId, long runId, long employmentId, BigDecimal grossPay, BigDecimal taxableGross,
            BigDecimal pph21Amount, BigDecimal bpjsEmp, BigDecimal bpjsEr, BigDecimal totalDed,
            BigDecimal netPay, BigDecimal carryForward, boolean isFinalPayroll, boolean exitOverrideUsed,
            String exitOverrideReason, long actorId
    ) {
        jdbcTemplate.update("""
                INSERT INTO hrms.payroll_run_employee
                (tenant_id, payroll_run_id, employment_id, gross_pay, taxable_gross, pph21_amount,
                 bpjs_employee_total, bpjs_employer_total, total_deduction, net_pay, carry_forward_deduction,
                 is_final_payroll, exit_override_used, exit_override_reason, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, runId, employmentId, grossPay, taxableGross, pph21Amount,
                bpjsEmp, bpjsEr, totalDed, netPay, carryForward, isFinalPayroll,
                exitOverrideUsed, exitOverrideReason, actorId, actorId);
    }

    public void insertRunSnapshot(
            long tenantId, long runId, long employmentId, Long siteId, long taxOfficeId,
            String ptkpStatus, String taxCategory, String taxMethod, String snapshotJson, long actorId
    ) {
        jdbcTemplate.update("""
                INSERT INTO hrms.payroll_run_snapshot
                (tenant_id, payroll_run_id, employment_id, site_id, tax_office_id, ptkp_status,
                 tax_category, tax_method, snapshot_json, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)
                """, tenantId, runId, employmentId, siteId, taxOfficeId, ptkpStatus,
                taxCategory, taxMethod, snapshotJson, actorId);
    }

    public void insertPayrollLine(
            long tenantId, long runId, long employmentId, Long componentId, String componentCode,
            String componentName, String componentCategory, BigDecimal amount, BigDecimal carryForwardAmount,
            Long referencePeriodId, String notes, long actorId
    ) {
        jdbcTemplate.update("""
                INSERT INTO hrms.payroll_line
                (tenant_id, payroll_run_id, employment_id, payroll_component_id, component_code,
                 component_name, component_category, amount, carry_forward_amount, reference_period_id, notes, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, runId, employmentId, componentId, componentCode, componentName,
                componentCategory, amount, carryForwardAmount, referencePeriodId, notes, actorId);
    }

    public void updateRunTotalsAndStatus(
            long tenantId, long runId, String status, BigDecimal totalGross, BigDecimal totalDed,
            BigDecimal totalNet, int empCount, long actorId
    ) {
        jdbcTemplate.update("""
                UPDATE hrms.payroll_run
                SET status = ?, total_gross = ?, total_deduction = ?, total_net = ?, employee_count = ?,
                    updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, status, totalGross, totalDed, totalNet, empCount, actorId, tenantId, runId);
    }

    public void updateRunStatus(long tenantId, long runId, String status, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.payroll_run
                SET status = ?, updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, status, actorId, tenantId, runId);
    }

    public void markRunReopened(long tenantId, long runId, String reason, long actorId, Instant reopenedAt) {
        jdbcTemplate.update("""
                UPDATE hrms.payroll_run
                SET status = 'CALCULATED', reopen_reason = ?, reopened_by = ?, reopened_at = ?,
                    updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, reason, actorId, Timestamp.from(reopenedAt), actorId, tenantId, runId);
    }

    public void markRunCancelled(long tenantId, long runId, String reason, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.payroll_run
                SET status = 'CANCELLED', cancel_reason = ?, updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, reason, actorId, tenantId, runId);
    }

    public void markRunPublished(long tenantId, long runId, Instant publishedAt, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.payroll_run
                SET published_at = ?, updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, Timestamp.from(publishedAt), actorId, tenantId, runId);
    }

    public void markExitOverrideOnRunEmployee(long tenantId, long runId, long employmentId, String reason, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.payroll_run_employee
                SET exit_override_used = true, exit_override_reason = ?, updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND payroll_run_id = ? AND employment_id = ?
                """, reason, actorId, tenantId, runId, employmentId);
    }

    public List<PayrollRunEmployeeRow> listRunEmployees(long tenantId, long runId) {
        return jdbcTemplate.query("""
                SELECT pre.id, pre.tenant_id, pre.payroll_run_id, pre.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       pre.gross_pay, pre.taxable_gross, pre.pph21_amount,
                       pre.bpjs_employee_total, pre.bpjs_employer_total,
                       pre.total_deduction, pre.net_pay, pre.carry_forward_deduction,
                       pre.is_final_payroll, pre.exit_override_used
                FROM hrms.payroll_run_employee pre
                JOIN hrms.employment e ON e.id = pre.employment_id AND e.tenant_id = pre.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE pre.tenant_id = ? AND pre.payroll_run_id = ?
                ORDER BY e.employee_code ASC
                """, RUN_EMP_MAPPER, tenantId, runId);
    }

    public List<PayrollLineRow> listRunLines(long tenantId, long runId) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, payroll_run_id, employment_id, payroll_component_id,
                       component_code, component_name, component_category, amount,
                       carry_forward_amount, reference_period_id, notes
                FROM hrms.payroll_line
                WHERE tenant_id = ? AND payroll_run_id = ?
                ORDER BY employment_id, id
                """, LINE_MAPPER, tenantId, runId);
    }

    public List<PayrollRunSnapshotRow> listRunSnapshots(long tenantId, long runId) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, payroll_run_id, employment_id, site_id, tax_office_id,
                       ptkp_status, tax_category, tax_method, snapshot_json::text AS snapshot_json
                FROM hrms.payroll_run_snapshot
                WHERE tenant_id = ? AND payroll_run_id = ?
                ORDER BY employment_id
                """, SNAPSHOT_MAPPER, tenantId, runId);
    }

    public long insertAdjustment(
            long tenantId, long employmentId, long referencePeriodId, Long targetRunId,
            long componentId, BigDecimal amount, String reason, long actorId
    ) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.payroll_adjustment
                    (tenant_id, employment_id, reference_period_id, target_run_id, payroll_component_id,
                     amount, reason, status, approved_by, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'APPROVED', ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setLong(2, employmentId);
            ps.setLong(3, referencePeriodId);
            if (targetRunId != null) ps.setLong(4, targetRunId); else ps.setNull(4, java.sql.Types.BIGINT);
            ps.setLong(5, componentId);
            ps.setBigDecimal(6, amount);
            ps.setString(7, reason);
            ps.setLong(8, actorId);
            ps.setLong(9, actorId);
            ps.setLong(10, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public Optional<PayrollAdjustmentRow> findAdjustmentById(long tenantId, long id) {
        List<PayrollAdjustmentRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, employment_id, reference_period_id, target_run_id,
                       payroll_component_id, amount, reason, status, approved_by, created_at
                FROM hrms.payroll_adjustment
                WHERE tenant_id = ? AND id = ?
                """, ADJ_MAPPER, tenantId, id);
        return rows.stream().findFirst();
    }

    public void upsertPayslipDocument(
            long tenantId, long runId, long employmentId, String storageKey, boolean isPublished, Instant publishedAt, long actorId
    ) {
        jdbcTemplate.update("""
                INSERT INTO hrms.payslip_document
                (tenant_id, payroll_run_id, employment_id, storage_key, is_published, published_at, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, payroll_run_id, employment_id)
                DO UPDATE SET is_published = EXCLUDED.is_published,
                              published_at = EXCLUDED.published_at,
                              storage_key = EXCLUDED.storage_key
                """, tenantId, runId, employmentId, storageKey, isPublished,
                publishedAt != null ? Timestamp.from(publishedAt) : null, actorId);
    }

    public Optional<PayslipDocumentRow> findPublishedPayslip(long tenantId, long runId, long employmentId) {
        List<PayslipDocumentRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, payroll_run_id, employment_id, storage_key, is_published, published_at
                FROM hrms.payslip_document
                WHERE tenant_id = ? AND payroll_run_id = ? AND employment_id = ? AND is_published = true
                """, (rs, i) -> {
            Timestamp pub = rs.getTimestamp("published_at");
            return new PayslipDocumentRow(
                    rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("payroll_run_id"),
                    rs.getLong("employment_id"), rs.getString("storage_key"),
                    rs.getBoolean("is_published"), pub != null ? pub.toInstant() : null
            );
        }, tenantId, runId, employmentId);
        return rows.stream().findFirst();
    }

    public List<TaxOfficeRecapRow> findTaxOfficeRecap(long tenantId, long runId) {
        return jdbcTemplate.query("""
                SELECT s.tax_office_id,
                       COALESCE(t.kpp_code, t.tax_office_code) AS kpp_code,
                       t.kpp_name,
                       COUNT(pre.id) AS employee_count,
                       COALESCE(SUM(pre.gross_pay), 0) AS total_gross,
                       COALESCE(SUM(pre.taxable_gross), 0) AS total_taxable_gross,
                       COALESCE(SUM(pre.pph21_amount), 0) AS total_pph21
                FROM hrms.payroll_run_snapshot s
                JOIN hrms.payroll_run_employee pre
                  ON pre.payroll_run_id = s.payroll_run_id AND pre.employment_id = s.employment_id AND pre.tenant_id = s.tenant_id
                JOIN hrms.tax_office t ON t.id = s.tax_office_id AND t.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.payroll_run_id = ?
                GROUP BY s.tax_office_id, COALESCE(t.kpp_code, t.tax_office_code), t.kpp_name
                ORDER BY s.tax_office_id
                """, (rs, i) -> new TaxOfficeRecapRow(
                rs.getLong("tax_office_id"),
                rs.getString("kpp_code"),
                rs.getString("kpp_name"),
                rs.getInt("employee_count"),
                rs.getBigDecimal("total_gross"),
                rs.getBigDecimal("total_taxable_gross"),
                rs.getBigDecimal("total_pph21")
        ), tenantId, runId);
    }

    public List<BankExportRow> findBankExportRows(long tenantId, long runId) {
        return jdbcTemplate.query("""
                SELECT pre.employment_id, e.employee_code, p.full_name AS employee_name,
                       COALESCE(eba.bank_code, '-') AS bank_code,
                       COALESCE(eba.account_holder_name, p.full_name) AS account_holder_name,
                       pre.net_pay
                FROM hrms.payroll_run_employee pre
                JOIN hrms.employment e ON e.id = pre.employment_id AND e.tenant_id = pre.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                LEFT JOIN hrms.employment_bank_account eba
                  ON eba.employment_id = e.id AND eba.tenant_id = e.tenant_id AND eba.is_primary = true AND eba.is_active = true
                WHERE pre.tenant_id = ? AND pre.payroll_run_id = ? AND pre.net_pay > 0
                ORDER BY e.employee_code
                """, (rs, i) -> new BankExportRow(
                rs.getLong("employment_id"),
                rs.getString("employee_code"),
                rs.getString("employee_name"),
                rs.getString("bank_code"),
                rs.getString("account_holder_name"),
                "****",
                rs.getBigDecimal("net_pay")
        ), tenantId, runId);
    }
}
