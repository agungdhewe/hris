package hris.hrms.compensation.repository;

import hris.hrms.compensation.domain.CompensationModels.CompensationAssignmentRow;
import hris.hrms.compensation.domain.CompensationModels.PayrollComponentRow;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public class CompensationRepository {

    private final JdbcTemplate jdbcTemplate;

    public CompensationRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private static final RowMapper<PayrollComponentRow> COMPONENT_MAPPER = (rs, i) -> new PayrollComponentRow(
            rs.getLong("id"),
            rs.getLong("tenant_id"),
            rs.getObject("company_id", Long.class),
            rs.getString("component_code"),
            rs.getString("name"),
            rs.getString("category"),
            rs.getBoolean("is_prorated"),
            rs.getBoolean("is_taxable"),
            rs.getString("tax_method_override"),
            rs.getString("tax_deduction_type"),
            rs.getBoolean("is_bpjs_basis"),
            rs.getString("half_day_leave_rule"),
            rs.getInt("priority_order"),
            rs.getString("source_type"),
            rs.getBoolean("is_active"),
            rs.getTimestamp("created_at").toInstant()
    );

    private static final RowMapper<CompensationAssignmentRow> ASSIGNMENT_MAPPER = (rs, i) -> {
        Date endDate = rs.getDate("end_date");
        return new CompensationAssignmentRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("employment_id"),
                rs.getString("employee_code"),
                rs.getString("employee_name"),
                rs.getLong("payroll_component_id"),
                rs.getString("component_code"),
                rs.getString("component_name"),
                rs.getString("component_category"),
                rs.getBigDecimal("amount"),
                rs.getDate("effective_date").toLocalDate(),
                endDate != null ? endDate.toLocalDate() : null,
                rs.getString("source"),
                rs.getString("reason"),
                rs.getString("sp_override_reason"),
                rs.getTimestamp("created_at").toInstant()
        );
    };

    public long insertComponent(
            long tenantId, Long companyId, String code, String name, String category,
            boolean isProrated, boolean isTaxable, String taxMethodOverride, String taxDeductionType,
            boolean isBpjsBasis, String halfDayLeaveRule, int priorityOrder, String sourceType, long actorId
    ) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.payroll_component
                    (tenant_id, company_id, component_code, name, category, is_prorated, is_taxable,
                     tax_method_override, tax_deduction_type, is_bpjs_basis, half_day_leave_rule,
                     priority_order, source_type, is_active, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            if (companyId != null) ps.setLong(2, companyId); else ps.setNull(2, java.sql.Types.BIGINT);
            ps.setString(3, code);
            ps.setString(4, name);
            ps.setString(5, category);
            ps.setBoolean(6, isProrated);
            ps.setBoolean(7, isTaxable);
            ps.setString(8, taxMethodOverride);
            ps.setString(9, taxDeductionType);
            ps.setBoolean(10, isBpjsBasis);
            ps.setString(11, halfDayLeaveRule);
            ps.setInt(12, priorityOrder);
            ps.setString(13, sourceType);
            ps.setLong(14, actorId);
            ps.setLong(15, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public List<PayrollComponentRow> listComponents(long tenantId, Long companyId, boolean activeOnly) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, component_code, name, category, is_prorated, is_taxable,
                       tax_method_override, tax_deduction_type, is_bpjs_basis, half_day_leave_rule,
                       priority_order, source_type, is_active, created_at
                FROM hrms.payroll_component
                WHERE tenant_id = ?
                  AND (?::bigint IS NULL OR company_id IS NULL OR company_id = ?::bigint)
                  AND (? = false OR is_active = true)
                ORDER BY priority_order ASC, id ASC
                """, COMPONENT_MAPPER, tenantId, companyId, companyId, activeOnly);
    }

    public Optional<PayrollComponentRow> findComponentById(long tenantId, long id) {
        List<PayrollComponentRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, component_code, name, category, is_prorated, is_taxable,
                       tax_method_override, tax_deduction_type, is_bpjs_basis, half_day_leave_rule,
                       priority_order, source_type, is_active, created_at
                FROM hrms.payroll_component
                WHERE tenant_id = ? AND id = ?
                """, COMPONENT_MAPPER, tenantId, id);
        return rows.stream().findFirst();
    }

    public Optional<PayrollComponentRow> findComponentByCode(long tenantId, long companyId, String code) {
        List<PayrollComponentRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, component_code, name, category, is_prorated, is_taxable,
                       tax_method_override, tax_deduction_type, is_bpjs_basis, half_day_leave_rule,
                       priority_order, source_type, is_active, created_at
                FROM hrms.payroll_component
                WHERE tenant_id = ? AND component_code = ?
                  AND (company_id = ? OR company_id IS NULL)
                ORDER BY company_id DESC NULLS LAST
                LIMIT 1
                """, COMPONENT_MAPPER, tenantId, code, companyId);
        return rows.stream().findFirst();
    }

    public boolean isComponentReferenced(long tenantId, long componentId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT (
                    (SELECT COUNT(*) FROM hrms.compensation_assignment WHERE tenant_id = ? AND payroll_component_id = ? AND is_deleted = false)
                    + (SELECT COUNT(*) FROM hrms.payroll_line WHERE tenant_id = ? AND payroll_component_id = ?)
                )
                """, Integer.class, tenantId, componentId, tenantId, componentId);
        return count != null && count > 0;
    }

    public void deactivateComponent(long tenantId, long componentId, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.payroll_component
                SET is_active = false, updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, actorId, tenantId, componentId);
    }

    public long insertAssignment(
            long tenantId, long employmentId, long componentId, BigDecimal amount,
            LocalDate effectiveDate, LocalDate endDate, String source, String reason,
            String spOverrideReason, long actorId
    ) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.compensation_assignment
                    (tenant_id, employment_id, payroll_component_id, amount, effective_date, end_date,
                     source, reason, sp_override_reason, is_deleted, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, false, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setLong(2, employmentId);
            ps.setLong(3, componentId);
            ps.setBigDecimal(4, amount);
            ps.setDate(5, Date.valueOf(effectiveDate));
            if (endDate != null) ps.setDate(6, Date.valueOf(endDate)); else ps.setNull(6, java.sql.Types.DATE);
            ps.setString(7, source);
            ps.setString(8, reason);
            ps.setString(9, spOverrideReason);
            ps.setLong(10, actorId);
            ps.setLong(11, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public Optional<CompensationAssignmentRow> findAssignmentById(long tenantId, long id) {
        List<CompensationAssignmentRow> rows = jdbcTemplate.query("""
                SELECT ca.id, ca.tenant_id, ca.employment_id, e.employee_code, p.full_name AS employee_name,
                       ca.payroll_component_id, pc.component_code, pc.name AS component_name, pc.category AS component_category,
                       ca.amount, ca.effective_date, ca.end_date, ca.source, ca.reason, ca.sp_override_reason, ca.created_at
                FROM hrms.compensation_assignment ca
                JOIN hrms.employment e ON e.id = ca.employment_id AND e.tenant_id = ca.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                JOIN hrms.payroll_component pc ON pc.id = ca.payroll_component_id AND pc.tenant_id = ca.tenant_id
                WHERE ca.tenant_id = ? AND ca.id = ? AND ca.is_deleted = false
                """, ASSIGNMENT_MAPPER, tenantId, id);
        return rows.stream().findFirst();
    }

    public List<CompensationAssignmentRow> listAssignments(long tenantId, Long employmentId, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT ca.id, ca.tenant_id, ca.employment_id, e.employee_code, p.full_name AS employee_name,
                       ca.payroll_component_id, pc.component_code, pc.name AS component_name, pc.category AS component_category,
                       ca.amount, ca.effective_date, ca.end_date, ca.source, ca.reason, ca.sp_override_reason, ca.created_at
                FROM hrms.compensation_assignment ca
                JOIN hrms.employment e ON e.id = ca.employment_id AND e.tenant_id = ca.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                JOIN hrms.payroll_component pc ON pc.id = ca.payroll_component_id AND pc.tenant_id = ca.tenant_id
                WHERE ca.tenant_id = ? AND ca.is_deleted = false
                  AND (?::bigint IS NULL OR ca.employment_id = ?::bigint)
                ORDER BY ca.effective_date DESC, ca.id DESC
                LIMIT ? OFFSET ?
                """, ASSIGNMENT_MAPPER, tenantId, employmentId, employmentId, limit, offset);
    }

    public List<CompensationAssignmentRow> findEffectiveAssignmentsInRange(
            long tenantId, long employmentId, LocalDate periodStart, LocalDate periodEnd
    ) {
        return jdbcTemplate.query("""
                SELECT ca.id, ca.tenant_id, ca.employment_id, e.employee_code, p.full_name AS employee_name,
                       ca.payroll_component_id, pc.component_code, pc.name AS component_name, pc.category AS component_category,
                       ca.amount, ca.effective_date, ca.end_date, ca.source, ca.reason, ca.sp_override_reason, ca.created_at
                FROM hrms.compensation_assignment ca
                JOIN hrms.employment e ON e.id = ca.employment_id AND e.tenant_id = ca.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                JOIN hrms.payroll_component pc ON pc.id = ca.payroll_component_id AND pc.tenant_id = ca.tenant_id
                WHERE ca.tenant_id = ? AND ca.employment_id = ? AND ca.is_deleted = false
                  AND pc.is_active = true
                  AND ca.effective_date <= ?
                  AND (ca.end_date IS NULL OR ca.end_date >= ?)
                ORDER BY pc.priority_order ASC, ca.effective_date ASC, ca.id ASC
                """, ASSIGNMENT_MAPPER, tenantId, employmentId, Date.valueOf(periodEnd), Date.valueOf(periodStart));
    }

    public boolean hasLockedOrPaidPeriodContaining(long tenantId, long companyId, LocalDate effectiveDate) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM hrms.payroll_period
                WHERE tenant_id = ? AND company_id = ?
                  AND status IN ('LOCKED', 'CLOSED')
                  AND pay_period_start <= ? AND pay_period_end >= ?
                """, Integer.class, tenantId, companyId, Date.valueOf(effectiveDate), Date.valueOf(effectiveDate));
        return count != null && count > 0;
    }

    public void softDeleteFutureAssignment(long tenantId, long id, String reason, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.compensation_assignment
                SET is_deleted = true, reason = COALESCE(?, reason), updated_by = ?, updated_at = NOW(), version = version + 1
                WHERE tenant_id = ? AND id = ?
                """, reason, actorId, tenantId, id);
    }
}
