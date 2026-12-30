package hris.hrms.audit.repository;

import hris.hrms.audit.dto.AuditLogDtos.AuditLogDetailResponse;
import hris.hrms.audit.dto.AuditLogDtos.AuditLogFilter;
import hris.hrms.audit.dto.AuditLogDtos.AuditLogSummaryItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Repositori read-only untuk penelusuran {@code hrms.audit_log} (dilindungi RLS).
 * Seluruh filter memakai parameterized query dan sorting memakai whitelist eksplisit.
 */
@Repository
public class AuditLogRepository {

    private static final Map<String, String> SORT_WHITELIST = Map.of(
            "eventId", "event_id",
            "occurredAt", "occurred_at",
            "action", "action",
            "entityType", "entity_type"
    );

    private final JdbcTemplate jdbcTemplate;

    public AuditLogRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public List<AuditLogSummaryItem> search(
            long tenantId,
            AuditLogFilter filter,
            Long forcedCompanyId,
            Set<String> allowedEntityTypes,
            Set<String> forbiddenActions
    ) {
        String orderCol = resolveSortColumn(filter.sortBy());
        String dir = resolveSortDir(filter.sortDir());
        int safeSize = Math.min(Math.max(filter.size(), 1), 100);
        int offset = Math.max(filter.page(), 0) * safeSize;

        StringBuilder sql = new StringBuilder("""
                SELECT event_id, company_id, occurred_at, actor_type, actor_id, actor_role,
                       impersonator_or_delegate_id, action, entity_type, entity_id, reason, correlation_id
                FROM hrms.audit_log
                WHERE tenant_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(tenantId);

        if (filter.from() != null) {
            sql.append(" AND occurred_at >= ?");
            params.add(Timestamp.from(filter.from()));
        }
        if (filter.to() != null) {
            sql.append(" AND occurred_at <= ?");
            params.add(Timestamp.from(filter.to()));
        }
        if (filter.actorType() != null && !filter.actorType().isBlank()) {
            sql.append(" AND actor_type = ?");
            params.add(filter.actorType().trim());
        }
        if (filter.actorId() != null) {
            sql.append(" AND actor_id = ?");
            params.add(filter.actorId());
        }
        if (filter.action() != null && !filter.action().isBlank()) {
            sql.append(" AND action = ?");
            params.add(filter.action().trim());
        }
        if (filter.entityType() != null && !filter.entityType().isBlank()) {
            sql.append(" AND entity_type = ?");
            params.add(filter.entityType().trim());
        }
        if (filter.entityId() != null && !filter.entityId().isBlank()) {
            sql.append(" AND entity_id = ?");
            params.add(filter.entityId().trim());
        }
        Long effectiveCompanyId = forcedCompanyId != null ? forcedCompanyId : filter.companyId();
        if (effectiveCompanyId != null) {
            sql.append(" AND company_id = ?");
            params.add(effectiveCompanyId);
        }
        if (filter.correlationId() != null && !filter.correlationId().isBlank()) {
            sql.append(" AND correlation_id = ?");
            params.add(filter.correlationId().trim());
        }
        if (allowedEntityTypes != null && !allowedEntityTypes.isEmpty()) {
            sql.append(" AND entity_type IN (")
                    .append(String.join(",", Collections.nCopies(allowedEntityTypes.size(), "?")))
                    .append(")");
            params.addAll(allowedEntityTypes);
        }
        if (forbiddenActions != null && !forbiddenActions.isEmpty()) {
            sql.append(" AND action NOT IN (")
                    .append(String.join(",", Collections.nCopies(forbiddenActions.size(), "?")))
                    .append(")");
            params.addAll(forbiddenActions);
        }

        sql.append(" ORDER BY ").append(orderCol).append(" ").append(dir).append(", event_id DESC LIMIT ? OFFSET ?");
        params.add(safeSize);
        params.add(offset);

        return jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> new AuditLogSummaryItem(
                        rs.getLong("event_id"),
                        (Long) rs.getObject("company_id"),
                        rs.getTimestamp("occurred_at").toInstant(),
                        rs.getString("actor_type"),
                        (Long) rs.getObject("actor_id"),
                        rs.getString("actor_role"),
                        (Long) rs.getObject("impersonator_or_delegate_id"),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        rs.getString("entity_id"),
                        rs.getString("reason"),
                        rs.getString("correlation_id")
                ),
                params.toArray()
        );
    }

    public Optional<AuditLogDetailResponse> findByEventId(long tenantId, long eventId) {
        return jdbcTemplate.query(
                """
                SELECT event_id, company_id, occurred_at, actor_type, actor_id, actor_role,
                       impersonator_or_delegate_id, action, entity_type, entity_id,
                       before_snapshot::text AS before_snapshot, after_snapshot::text AS after_snapshot,
                       reason, host(ip_address) AS ip_address, user_agent, correlation_id
                FROM hrms.audit_log
                WHERE tenant_id = ? AND event_id = ?
                """,
                (rs, rowNum) -> new AuditLogDetailResponse(
                        rs.getLong("event_id"),
                        (Long) rs.getObject("company_id"),
                        rs.getTimestamp("occurred_at").toInstant(),
                        rs.getString("actor_type"),
                        (Long) rs.getObject("actor_id"),
                        rs.getString("actor_role"),
                        (Long) rs.getObject("impersonator_or_delegate_id"),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        rs.getString("entity_id"),
                        rs.getString("before_snapshot"),
                        rs.getString("after_snapshot"),
                        rs.getString("reason"),
                        rs.getString("ip_address"),
                        rs.getString("user_agent"),
                        rs.getString("correlation_id")
                ),
                tenantId, eventId
        ).stream().findFirst();
    }

    public Optional<Long> findCompanyScopeForAuditor(long tenantId, long userId) {
        return jdbcTemplate.query(
                """
                SELECT scope_company_id
                FROM hrms.role_assignment
                WHERE tenant_id = ? AND user_account_id = ? AND role_code = 'AUDITOR'
                  AND is_active = true AND scope_type IN ('EMPLOYER_COMPANY', 'WORK_COMPANY')
                LIMIT 1
                """,
                (rs, rowNum) -> (Long) rs.getObject("scope_company_id"),
                tenantId, userId
        ).stream().findFirst();
    }

    private static String resolveSortColumn(String sortBy) {
        if (sortBy == null || sortBy.isBlank()) {
            return "occurred_at";
        }
        String mapped = SORT_WHITELIST.get(sortBy.trim());
        if (mapped == null) {
            throw new IllegalArgumentException("Parameter sort tidak valid: " + sortBy);
        }
        return mapped;
    }

    private static String resolveSortDir(String sortDir) {
        if (sortDir == null || sortDir.isBlank()) {
            return "DESC";
        }
        String upper = sortDir.trim().toUpperCase();
        if (!"ASC".equals(upper) && !"DESC".equals(upper)) {
            throw new IllegalArgumentException("Arah sort tidak valid.");
        }
        return upper;
    }
}
