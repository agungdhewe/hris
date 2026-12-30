package hris.hrms.audit.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.dto.AuditLogDtos.AuditLogDetailResponse;
import hris.hrms.audit.dto.AuditLogDtos.AuditLogFilter;
import hris.hrms.audit.dto.AuditLogDtos.AuditLogSummaryItem;
import hris.hrms.audit.repository.AuditLogRepository;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Layanan baca & export {@code audit_log} (read-only, scoping RBAC ketat, dan self-auditing).
 */
@Service
public class AuditQueryService {

    private static final Set<String> ALLOWED_ROLES = Set.of("AUDITOR", "SYSTEM_ADMIN", "HR_ADMIN", "PAYROLL_OFFICER");

    private static final Set<String> HR_ENTITY_TYPES = Set.of(
            "person", "employment", "assignment", "person_document", "employment_bank_account",
            "leave_request", "mutation", "disciplinary", "exit_clearance", "holiday_calendar",
            "site", "org_unit", "job_position"
    );

    private static final Set<String> PAYROLL_ENTITY_TYPES = Set.of(
            "payroll_period", "payroll_run", "payroll_adjustment", "pay_group",
            "employment_bank_account", "tax_office"
    );

    private static final Set<String> NON_PAYROLL_AUTH_ACTIONS = Set.of(
            "LOGIN_FAILED", "LOGIN_SUCCESS", "MFA_ENROLLED", "PASSWORD_RESET", "PASSWORD_RESET_REQUESTED"
    );

    private final AuditLogRepository repository;
    private final AuditLogService auditLogService;
    private final TenantRlsService tenantRlsService;

    public AuditQueryService(
            AuditLogRepository repository,
            AuditLogService auditLogService,
            TenantRlsService tenantRlsService
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
    }

    public List<AuditLogSummaryItem> search(HrisSessionPrincipal actor, AuditLogFilter filter) {
        ScopePolicy scope = resolveScopePolicy(actor, filter);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            Long forcedCompanyId = resolveAuditorCompanyScope(actor, filter.companyId());
            return repository.search(
                    actor.tenantId(), filter, forcedCompanyId,
                    scope.allowedEntityTypes(), scope.forbiddenActions()
            );
        });
    }

    public AuditLogDetailResponse getDetail(HrisSessionPrincipal actor, long eventId) {
        ScopePolicy scope = resolveScopePolicy(actor, null);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            Long forcedCompanyId = resolveAuditorCompanyScope(actor, null);
            AuditLogDetailResponse detail = repository.findByEventId(actor.tenantId(), eventId)
                    .orElseThrow(() -> new ResourceNotFoundException("Audit log tidak ditemukan."));
            if (forcedCompanyId != null && !forcedCompanyId.equals(detail.companyId())) {
                throw new AccessDeniedException("Anda tidak memiliki akses ke audit log company lain.");
            }
            if (scope.allowedEntityTypes() != null && !scope.allowedEntityTypes().contains(detail.entityType())) {
                throw new AccessDeniedException("Anda tidak memiliki akses ke domain audit ini.");
            }
            if (scope.forbiddenActions() != null && scope.forbiddenActions().contains(detail.action())) {
                throw new AccessDeniedException("Anda tidak memiliki akses ke event keamanan ini.");
            }
            return detail;
        });
    }

    public String exportCsv(HrisSessionPrincipal actor, AuditLogFilter filter, String ip, String ua) {
        ScopePolicy scope = resolveScopePolicy(actor, filter);
        AuditLogFilter exportFilter = new AuditLogFilter(
                filter.from(), filter.to(), filter.actorType(), filter.actorId(),
                filter.action(), filter.entityType(), filter.entityId(), filter.companyId(),
                filter.correlationId(), filter.sortBy(), filter.sortDir(), 0, 100
        );

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            Long forcedCompanyId = resolveAuditorCompanyScope(actor, filter.companyId());
            List<AuditLogSummaryItem> rows = repository.search(
                    actor.tenantId(), exportFilter, forcedCompanyId,
                    scope.allowedEntityTypes(), scope.forbiddenActions()
            );

            // Self-auditing wajib (BR-AUD-04, TC-AUD-P05)
            String cid = MDC.get(CorrelationIdFilter.MDC_KEY);
            auditLogService.record(new AuditEventRequest(
                    actor.tenantId(), forcedCompanyId != null ? forcedCompanyId : filter.companyId(),
                    AuditEventRequest.ActorType.USER, actor.userId(), String.join(",", actor.roles()),
                    null, "AUDIT_EXPORT", "audit_log", "CSV",
                    null, Map.of("exportedRows", rows.size(), "filterAction", String.valueOf(filter.action())),
                    "Export audit_log CSV", ip, ua,
                    (cid != null && !cid.isBlank()) ? cid : UUID.randomUUID().toString()
            ));

            StringBuilder csv = new StringBuilder("event_id,occurred_at,actor_type,actor_id,action,entity_type,entity_id,company_id,correlation_id\n");
            for (AuditLogSummaryItem item : rows) {
                csv.append(item.eventId()).append(',')
                        .append(escapeCsv(item.occurredAt().toString())).append(',')
                        .append(escapeCsv(item.actorType())).append(',')
                        .append(item.actorId() != null ? item.actorId() : "").append(',')
                        .append(escapeCsv(item.action())).append(',')
                        .append(escapeCsv(item.entityType())).append(',')
                        .append(escapeCsv(item.entityId())).append(',')
                        .append(item.companyId() != null ? item.companyId() : "").append(',')
                        .append(escapeCsv(item.correlationId())).append('\n');
            }
            return csv.toString();
        });
    }

    private Long resolveAuditorCompanyScope(HrisSessionPrincipal actor, Long requestedCompanyId) {
        if (!actor.roles().contains("AUDITOR") || actor.roles().contains("SYSTEM_ADMIN")) {
            return null;
        }
        Long scopedCompanyId = repository.findCompanyScopeForAuditor(actor.tenantId(), actor.userId()).orElse(null);
        if (scopedCompanyId != null && requestedCompanyId != null && !scopedCompanyId.equals(requestedCompanyId)) {
            throw new AccessDeniedException("AUDITOR hanya boleh mengakses company yang ditugaskan.");
        }
        return scopedCompanyId;
    }

    private static ScopePolicy resolveScopePolicy(HrisSessionPrincipal actor, AuditLogFilter filter) {
        if (actor.roles().stream().noneMatch(ALLOWED_ROLES::contains)) {
            throw new AccessDeniedException("Anda tidak memiliki akses ke audit-versioning.");
        }
        if (actor.roles().contains("SYSTEM_ADMIN") || actor.roles().contains("AUDITOR")) {
            return new ScopePolicy(null, null);
        }
        if (actor.roles().contains("HR_ADMIN")) {
            if (filter != null && filter.entityType() != null && !filter.entityType().isBlank()
                    && !HR_ENTITY_TYPES.contains(filter.entityType().trim())) {
                throw new AccessDeniedException("HR_ADMIN hanya dapat mengakses audit log domain HR.");
            }
            return new ScopePolicy(HR_ENTITY_TYPES, NON_PAYROLL_AUTH_ACTIONS);
        }
        // PAYROLL_OFFICER
        if (filter != null && ((filter.action() != null && NON_PAYROLL_AUTH_ACTIONS.contains(filter.action().trim()))
                || (filter.entityType() != null && !filter.entityType().isBlank()
                && !PAYROLL_ENTITY_TYPES.contains(filter.entityType().trim())))) {
            throw new AccessDeniedException("PAYROLL_OFFICER hanya dapat mengakses audit log domain payroll.");
        }
        return new ScopePolicy(PAYROLL_ENTITY_TYPES, NON_PAYROLL_AUTH_ACTIONS);
    }

    private static String escapeCsv(String v) {
        if (v == null) return "";
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    private record ScopePolicy(Set<String> allowedEntityTypes, Set<String> forbiddenActions) {}
}
