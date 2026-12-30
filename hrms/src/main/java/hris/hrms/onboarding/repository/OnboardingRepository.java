package hris.hrms.onboarding.repository;

import hris.hrms.onboarding.domain.OnboardingModels.OnboardingCaseRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTaskRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTemplateItemRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTemplateRow;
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
public class OnboardingRepository {

    private final JdbcTemplate jdbcTemplate;

    public OnboardingRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private static final RowMapper<OnboardingTemplateRow> TEMPLATE_MAPPER = (rs, i) -> new OnboardingTemplateRow(
            rs.getLong("id"),
            rs.getLong("tenant_id"),
            rs.getObject("company_id", Long.class),
            rs.getString("code"),
            rs.getString("name"),
            rs.getString("employment_type"),
            rs.getBoolean("is_active"),
            rs.getTimestamp("created_at").toInstant()
    );

    private static final RowMapper<OnboardingTemplateItemRow> TEMPLATE_ITEM_MAPPER = (rs, i) -> new OnboardingTemplateItemRow(
            rs.getLong("id"),
            rs.getLong("tenant_id"),
            rs.getLong("template_id"),
            rs.getString("task_name"),
            rs.getObject("pic_unit_id", Long.class),
            rs.getString("pic_role"),
            rs.getInt("due_offset_days"),
            rs.getBoolean("is_mandatory"),
            rs.getInt("sort_order")
    );

    private static final RowMapper<OnboardingCaseRow> CASE_MAPPER = (rs, i) -> {
        Date targetDate = rs.getDate("target_completion_date");
        Timestamp completedAt = rs.getTimestamp("completed_at");
        Timestamp cancelledAt = rs.getTimestamp("cancelled_at");
        return new OnboardingCaseRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("company_id"),
                rs.getLong("employment_id"),
                rs.getString("employee_code"),
                rs.getString("employee_name"),
                rs.getObject("template_id", Long.class),
                rs.getString("status"),
                rs.getDate("start_date").toLocalDate(),
                targetDate != null ? targetDate.toLocalDate() : null,
                completedAt != null ? completedAt.toInstant() : null,
                cancelledAt != null ? cancelledAt.toInstant() : null,
                rs.getString("cancel_reason"),
                rs.getTimestamp("created_at").toInstant()
        );
    };

    private static final RowMapper<OnboardingTaskRow> TASK_MAPPER = (rs, i) -> {
        Date dueDate = rs.getDate("due_date");
        Timestamp completedAt = rs.getTimestamp("completed_at");
        return new OnboardingTaskRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("case_id"),
                rs.getObject("template_item_id", Long.class),
                rs.getString("task_name"),
                rs.getObject("pic_unit_id", Long.class),
                rs.getString("pic_role"),
                dueDate != null ? dueDate.toLocalDate() : null,
                rs.getBoolean("is_mandatory"),
                rs.getString("status"),
                rs.getString("waived_reason"),
                rs.getObject("completed_by", Long.class),
                completedAt != null ? completedAt.toInstant() : null,
                rs.getObject("attachment_doc_id", Long.class),
                rs.getString("notes"),
                rs.getInt("sort_order")
        );
    };

    public long insertTemplate(long tenantId, Long companyId, String code, String name, String employmentType, long actorId) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.onboarding_template
                    (tenant_id, company_id, code, name, employment_type, is_active, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, true, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            if (companyId != null) ps.setLong(2, companyId); else ps.setNull(2, java.sql.Types.BIGINT);
            ps.setString(3, code);
            ps.setString(4, name);
            ps.setString(5, employmentType);
            ps.setLong(6, actorId);
            ps.setLong(7, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public void insertTemplateItem(long tenantId, long templateId, String taskName, Long picUnitId, String picRole,
                                   int dueOffsetDays, boolean isMandatory, int sortOrder, long actorId) {
        jdbcTemplate.update("""
                INSERT INTO hrms.onboarding_template_item
                (tenant_id, template_id, task_name, pic_unit_id, pic_role, due_offset_days, is_mandatory, sort_order, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, templateId, taskName, picUnitId, picRole, dueOffsetDays, isMandatory, sortOrder, actorId, actorId);
    }

    public List<OnboardingTemplateRow> listTemplates(long tenantId) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, code, name, employment_type, is_active, created_at
                FROM hrms.onboarding_template
                WHERE tenant_id = ?
                ORDER BY id DESC
                """, TEMPLATE_MAPPER, tenantId);
    }

    public Optional<OnboardingTemplateRow> findTemplateById(long tenantId, long templateId) {
        List<OnboardingTemplateRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, company_id, code, name, employment_type, is_active, created_at
                FROM hrms.onboarding_template
                WHERE tenant_id = ? AND id = ?
                """, TEMPLATE_MAPPER, tenantId, templateId);
        return rows.stream().findFirst();
    }

    public List<OnboardingTemplateItemRow> listTemplateItems(long tenantId, long templateId) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, template_id, task_name, pic_unit_id, pic_role, due_offset_days, is_mandatory, sort_order
                FROM hrms.onboarding_template_item
                WHERE tenant_id = ? AND template_id = ?
                ORDER BY sort_order, id
                """, TEMPLATE_ITEM_MAPPER, tenantId, templateId);
    }

    public long insertCase(long tenantId, long companyId, long employmentId, Long templateId,
                           LocalDate startDate, LocalDate targetCompletionDate, long actorId) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO hrms.onboarding_case
                    (tenant_id, company_id, employment_id, template_id, status, start_date, target_completion_date, created_by, updated_by)
                    VALUES (?, ?, ?, ?, 'IN_PROGRESS', ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setLong(2, companyId);
            ps.setLong(3, employmentId);
            if (templateId != null) ps.setLong(4, templateId); else ps.setNull(4, java.sql.Types.BIGINT);
            ps.setDate(5, Date.valueOf(startDate));
            if (targetCompletionDate != null) ps.setDate(6, Date.valueOf(targetCompletionDate)); else ps.setNull(6, java.sql.Types.DATE);
            ps.setLong(7, actorId);
            ps.setLong(8, actorId);
            return ps;
        }, kh);
        return ((Number) kh.getKeys().get("id")).longValue();
    }

    public void insertTask(long tenantId, long caseId, Long templateItemId, String taskName, Long picUnitId,
                           String picRole, LocalDate dueDate, boolean isMandatory, int sortOrder, long actorId) {
        jdbcTemplate.update("""
                INSERT INTO hrms.onboarding_task
                (tenant_id, case_id, template_item_id, task_name, pic_unit_id, pic_role, due_date, is_mandatory, status, sort_order, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?)
                """, tenantId, caseId, templateItemId, taskName, picUnitId, picRole,
                dueDate != null ? Date.valueOf(dueDate) : null, isMandatory, sortOrder, actorId, actorId);
    }

    public Optional<OnboardingCaseRow> findCaseById(long tenantId, long caseId) {
        List<OnboardingCaseRow> rows = jdbcTemplate.query("""
                SELECT oc.id, oc.tenant_id, oc.company_id, oc.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       oc.template_id, oc.status, oc.start_date, oc.target_completion_date,
                       oc.completed_at, oc.cancelled_at, oc.cancel_reason, oc.created_at
                FROM hrms.onboarding_case oc
                JOIN hrms.employment e ON e.id = oc.employment_id AND e.tenant_id = oc.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE oc.tenant_id = ? AND oc.id = ?
                """, CASE_MAPPER, tenantId, caseId);
        return rows.stream().findFirst();
    }

    public List<OnboardingCaseRow> listCases(long tenantId, Long companyId, String status, int limit, int offset) {
        return jdbcTemplate.query("""
                SELECT oc.id, oc.tenant_id, oc.company_id, oc.employment_id,
                       e.employee_code, p.full_name AS employee_name,
                       oc.template_id, oc.status, oc.start_date, oc.target_completion_date,
                       oc.completed_at, oc.cancelled_at, oc.cancel_reason, oc.created_at
                FROM hrms.onboarding_case oc
                JOIN hrms.employment e ON e.id = oc.employment_id AND e.tenant_id = oc.tenant_id
                JOIN hrms.person p ON p.id = e.person_id AND p.tenant_id = e.tenant_id
                WHERE oc.tenant_id = ?
                  AND (?::bigint IS NULL OR oc.company_id = ?::bigint)
                  AND (?::varchar IS NULL OR oc.status = ?::varchar)
                ORDER BY oc.id DESC
                LIMIT ? OFFSET ?
                """, CASE_MAPPER, tenantId, companyId, companyId, status, status, limit, offset);
    }

    public List<OnboardingTaskRow> listTasksByCase(long tenantId, long caseId) {
        return jdbcTemplate.query("""
                SELECT id, tenant_id, case_id, template_item_id, task_name, pic_unit_id, pic_role,
                       due_date, is_mandatory, status, waived_reason, completed_by, completed_at,
                       attachment_doc_id, notes, sort_order
                FROM hrms.onboarding_task
                WHERE tenant_id = ? AND case_id = ?
                ORDER BY sort_order, id
                """, TASK_MAPPER, tenantId, caseId);
    }

    public Optional<OnboardingTaskRow> findTaskById(long tenantId, long taskId) {
        List<OnboardingTaskRow> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, case_id, template_item_id, task_name, pic_unit_id, pic_role,
                       due_date, is_mandatory, status, waived_reason, completed_by, completed_at,
                       attachment_doc_id, notes, sort_order
                FROM hrms.onboarding_task
                WHERE tenant_id = ? AND id = ?
                """, TASK_MAPPER, tenantId, taskId);
        return rows.stream().findFirst();
    }

    public void updateTask(long tenantId, long taskId, String status, String waivedReason,
                           Long completedBy, Instant completedAt, Long attachmentDocId, String notes, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.onboarding_task
                SET status = ?, waived_reason = ?, completed_by = ?, completed_at = ?,
                    attachment_doc_id = COALESCE(?, attachment_doc_id), notes = ?,
                    updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, status, waivedReason, completedBy,
                completedAt != null ? Timestamp.from(completedAt) : null,
                attachmentDocId, notes, actorId, tenantId, taskId);
    }

    public int countIncompleteMandatoryTasks(long tenantId, long caseId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM hrms.onboarding_task
                WHERE tenant_id = ? AND case_id = ? AND is_mandatory = true AND status NOT IN ('DONE', 'WAIVED')
                """, Integer.class, tenantId, caseId);
        return count != null ? count : 0;
    }

    public void markCaseCompleted(long tenantId, long caseId, Instant completedAt, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.onboarding_case
                SET status = 'COMPLETED', completed_at = ?, updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, Timestamp.from(completedAt), actorId, tenantId, caseId);
    }

    public void markCaseCancelled(long tenantId, long caseId, Instant cancelledAt, String reason, long actorId) {
        jdbcTemplate.update("""
                UPDATE hrms.onboarding_case
                SET status = 'CANCELLED', cancelled_at = ?, cancel_reason = ?, updated_by = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, Timestamp.from(cancelledAt), reason, actorId, tenantId, caseId);
    }

    public Optional<Long> findActorActiveUnitId(long tenantId, long userId) {
        List<Long> rows = jdbcTemplate.query("""
                SELECT a.unit_id
                FROM hrms.user_account ua
                JOIN hrms.employment e ON e.person_id = ua.person_id AND e.tenant_id = ua.tenant_id
                JOIN hrms.assignment a ON a.employment_id = e.id AND a.tenant_id = e.tenant_id
                WHERE ua.tenant_id = ? AND ua.id = ? AND a.is_primary = true AND a.valid_to IS NULL
                ORDER BY a.id DESC
                LIMIT 1
                """, (rs, i) -> rs.getObject("unit_id", Long.class), tenantId, userId);
        return rows.stream().filter(java.util.Objects::nonNull).findFirst();
    }
}
