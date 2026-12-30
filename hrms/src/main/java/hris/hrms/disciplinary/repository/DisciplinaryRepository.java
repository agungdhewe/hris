package hris.hrms.disciplinary.repository;

import hris.hrms.disciplinary.domain.DisciplinaryModels.ActiveSpEffectSummary;
import hris.hrms.disciplinary.domain.DisciplinaryModels.DisciplinaryPolicySnapshot;
import hris.hrms.disciplinary.domain.DisciplinaryModels.DisciplinaryRecordRow;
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
public class DisciplinaryRepository {

    private final JdbcTemplate jdbcTemplate;

    public DisciplinaryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private static final RowMapper<DisciplinaryPolicySnapshot> POLICY_MAPPER = (rs, i) -> new DisciplinaryPolicySnapshot(
            rs.getLong("id"),
            rs.getLong("tenant_id"),
            rs.getObject("company_id", Long.class),
            rs.getString("level_code"),
            rs.getString("level_name"),
            rs.getInt("validity_months"),
            rs.getString("promotion_effect"),
            rs.getString("salary_effect"),
            rs.getString("mutation_effect"),
            rs.getString("bonus_effect"),
            rs.getBoolean("require_override_approval")
    );

    private static final RowMapper<DisciplinaryRecordRow> RECORD_MAPPER = (rs, i) -> {
        Timestamp revokedAt = rs.getTimestamp("revoked_at");
        return new DisciplinaryRecordRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("employer_company_id"),
                rs.getLong("employment_id"),
                rs.getString("employee_code"),
                rs.getString("employee_name"),
                rs.getLong("policy_id"),
                rs.getString("level_code"),
                rs.getDate("issue_date").toLocalDate(),
                rs.getDate("start_date").toLocalDate(),
                rs.getDate("end_date").toLocalDate(),
                rs.getString("reason"),
                rs.getObject("evidence_doc_id", Long.class),
                rs.getString("status"),
                rs.getString("revoked_reason"),
                rs.getObject("revoked_by", Long.class),
                revokedAt != null ? revokedAt.toInstant() : null,
                rs.getTimestamp("created_at").toInstant()
        );
    };

    public Optional<DisciplinaryPolicySnapshot> findPolicyById(long tenantId, long policyId) {
        List<DisciplinaryPolicySnapshot> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, level_code, level_name, validity_months,
                       promotion_effect, salary_effect, mutation_effect, bonus_effect, require_override_approval
                FROM hrms.disciplinary_level_policy
                WHERE tenant_id = ? AND id = ? AND is_active = true
                """, POLICY_MAPPER, tenantId, policyId);
        return rows.stream().findFirst();
    }

    public long insertRecord(long tenantId, long employerCompanyId, long employmentId, long policyId,
                             String levelCode, LocalDate issueDate, LocalDate startDate, LocalDate endDate,
                             String reason, Long evidenceDocId, long actorId) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.disciplinary_record
                    (tenant_id, employer_company_id, employment_id, policy_id, level_code,
                     issue_date, start_date, end_date, reason, evidence_doc_id, status, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setLong(2, employerCompanyId);
            ps.setLong(3, employmentId);
            ps.setLong(4, policyId);
            ps.setString(5, levelCode);
            ps.setDate(6, Date.valueOf(issueDate));
            ps.setDate(7, Date.valueOf(startDate));
            ps.setDate(8, Date.valueOf(endDate));
            ps.setString(9, reason);
            if (evidenceDocId != null) ps.setLong(10, evidenceDocId); else ps.setNull(10, java.sql.Types.BIGINT);
            ps.setLong(11, actorId);
            ps.setLong(12, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public Optional<DisciplinaryRecordRow> findById(long tenantId, long id) {
        List<DisciplinaryRecordRow> rows = jdbcTemplate.query("""
                SELECT dr.id, dr.tenant_id, dr.employer_company_id, dr.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       dr.policy_id, dr.level_code, dr.issue_date, dr.start_date, dr.end_date,
                       dr.reason, dr.evidence_doc_id, dr.status, dr.revoked_reason, dr.revoked_by,
                       dr.revoked_at, dr.created_at
                FROM hrms.disciplinary_record dr
                JOIN hrms.employment e ON e.id = dr.employment_id AND e.tenant_id = dr.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE dr.tenant_id = ? AND dr.id = ?
                """, RECORD_MAPPER, tenantId, id);
        return rows.stream().findFirst();
    }

    public List<DisciplinaryRecordRow> list(long tenantId, Long employerCompanyId, Long employmentId, String status, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT dr.id, dr.tenant_id, dr.employer_company_id, dr.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       dr.policy_id, dr.level_code, dr.issue_date, dr.start_date, dr.end_date,
                       dr.reason, dr.evidence_doc_id, dr.status, dr.revoked_reason, dr.revoked_by,
                       dr.revoked_at, dr.created_at
                FROM hrms.disciplinary_record dr
                JOIN hrms.employment e ON e.id = dr.employment_id AND e.tenant_id = dr.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE dr.tenant_id = ?
                  AND (?::bigint IS NULL OR dr.employer_company_id = ?::bigint)
                  AND (?::bigint IS NULL OR dr.employment_id = ?::bigint)
                  AND (?::varchar IS NULL OR dr.status = ?::varchar)
                ORDER BY dr.id DESC
                LIMIT ? OFFSET ?
                """, RECORD_MAPPER, tenantId, employerCompanyId, employerCompanyId, employmentId, employmentId, status, status, limit, offset);
    }

    public void markRevoked(long tenantId, long id, String reason, long actorId, Instant revokedAt) {
        jdbcTemplate.update("""
                UPDATE hrms.disciplinary_record
                SET status = 'REVOKED', revoked_reason = ?, revoked_by = ?, revoked_at = ?,
                    updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, reason, actorId, Timestamp.from(revokedAt), actorId, tenantId, id);
    }

    public int expirePastDueRecords(long tenantId, LocalDate today) {
        return jdbcTemplate.update("""
                UPDATE hrms.disciplinary_record
                SET status = 'EXPIRED', updated_at = NOW()
                WHERE tenant_id = ? AND status = 'ACTIVE' AND end_date < ?
                """, tenantId, Date.valueOf(today));
    }

    public ActiveSpEffectSummary findActiveEffectsForEmployment(long tenantId, long employmentId, LocalDate asOfDate) {
        List<DisciplinaryPolicySnapshot> activePolicies = jdbcTemplate.query("""
                SELECT dlp.id, dlp.tenant_id, dlp.company_id, dlp.level_code, dlp.level_name, dlp.validity_months,
                       dlp.promotion_effect, dlp.salary_effect, dlp.mutation_effect, dlp.bonus_effect, dlp.require_override_approval
                FROM hrms.disciplinary_record dr
                JOIN hrms.disciplinary_level_policy dlp ON dlp.id = dr.policy_id AND dlp.tenant_id = dr.tenant_id
                WHERE dr.tenant_id = ? AND dr.employment_id = ? AND dr.status = 'ACTIVE'
                  AND dr.start_date <= ? AND dr.end_date >= ?
                ORDER BY dr.id DESC
                """, POLICY_MAPPER, tenantId, employmentId, Date.valueOf(asOfDate), Date.valueOf(asOfDate));
        if (activePolicies.isEmpty()) {
            return ActiveSpEffectSummary.none();
        }
        String promo = "NONE";
        String salary = "NONE";
        String mutation = "NONE";
        boolean requireOverride = false;
        for (DisciplinaryPolicySnapshot p : activePolicies) {
            promo = maxEffect(promo, p.promotionEffect());
            salary = maxEffect(salary, p.salaryEffect());
            mutation = maxEffect(mutation, p.mutationEffect());
            if (p.requireOverrideApproval()) {
                requireOverride = true;
            }
        }
        return new ActiveSpEffectSummary(
                true,
                activePolicies.getFirst().levelCode(),
                promo,
                salary,
                mutation,
                requireOverride
        );
    }

    private static String maxEffect(String a, String b) {
        if ("BLOCK".equals(a) || "BLOCK".equals(b)) return "BLOCK";
        if ("WARN".equals(a) || "WARN".equals(b)) return "WARN";
        return "NONE";
    }
}
