package hris.hrms.mutation.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditEventRequest.ActorType;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.common.idempotency.IdempotencyService.IdempotencyResult;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.disciplinary.domain.DisciplinaryModels.ActiveSpEffectSummary;
import hris.hrms.disciplinary.service.DisciplinaryService;
import hris.hrms.employee.domain.EmployeeModels.AssignmentRow;
import hris.hrms.employee.domain.EmployeeModels.EmploymentRow;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.mutation.domain.MutationModels.MutationRequestRow;
import hris.hrms.mutation.dto.MutationDtos.CancelMutationRequest;
import hris.hrms.mutation.dto.MutationDtos.CreateMutationRequest;
import hris.hrms.mutation.repository.MutationRepository;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class MutationService {

    private static final String MODULE_CODE = "mutation";
    private static final Set<String> ALLOWED_TYPES = Set.of("INTERNAL", "CLIENT_PLACEMENT", "CROSS_COMPANY");
    private static final Set<String> ALLOWED_POLICIES = Set.of("REROUTE_TO_NEW_MANAGER", "KEEP_AT_OLD_MANAGER");

    private final MutationRepository repository;
    private final EmployeeRepository employeeRepository;
    private final DisciplinaryService disciplinaryService;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public MutationService(
            MutationRepository repository,
            EmployeeRepository employeeRepository,
            DisciplinaryService disciplinaryService,
            TenantRlsService tenantRlsService,
            ModuleAccessService moduleAccessService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.employeeRepository = Objects.requireNonNull(employeeRepository);
        this.disciplinaryService = Objects.requireNonNull(disciplinaryService);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public MutationRequestRow create(
            HrisSessionPrincipal actor,
            CreateMutationRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        String mutationType = request.mutationType().trim().toUpperCase();
        if (!ALLOWED_TYPES.contains(mutationType)) {
            throw new IllegalArgumentException("Jenis mutasi tidak valid: " + mutationType);
        }
        String approvalPolicy = request.pendingApprovalPolicy() != null && !request.pendingApprovalPolicy().isBlank()
                ? request.pendingApprovalPolicy().trim().toUpperCase()
                : "REROUTE_TO_NEW_MANAGER";
        if (!ALLOWED_POLICIES.contains(approvalPolicy)) {
            throw new IllegalArgumentException("Kebijakan pending approval tidak valid: " + approvalPolicy);
        }

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            EmploymentRow emp = employeeRepository.findEmploymentById(actor.tenantId(), request.employmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Data employment tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), emp.employerCompanyId(), MODULE_CODE);

            if (repository.existsActiveScheduledConflict(actor.tenantId(), emp.id())) {
                throw new ConflictException("MUTATION_SCHEDULED_CONFLICT",
                        "Masih ada mutasi terjadwal/pending aktif untuk karyawan ini.");
            }

            ActiveSpEffectSummary sp = disciplinaryService.getActiveEffectsInTransaction(
                    actor.tenantId(), emp.id(), request.effectiveDate());
            if ("BLOCK".equals(sp.mutationEffect())) {
                throw new ConflictException("SP_ACTIVE_BLOCKED",
                        "Mutasi diblokir oleh SP aktif (" + sp.highestLevelCode() + ").");
            }
            if ("WARN".equals(sp.mutationEffect()) && (request.spOverrideReason() == null || request.spOverrideReason().isBlank())) {
                throw new IllegalArgumentException(
                        "Karyawan memiliki SP aktif (" + sp.highestLevelCode() + "). Alasan override SP wajib diisi.");
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/mutations",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        AssignmentRow active = employeeRepository.findActivePrimaryAssignment(actor.tenantId(), emp.id()).orElse(null);
                        long fromCompanyId = active != null && active.workCompanyId() != null ? active.workCompanyId() : emp.employerCompanyId();
                        Long fromSiteId = active != null ? active.siteId() : null;
                        Long fromUnitId = active != null ? active.unitId() : null;
                        Long fromPositionId = active != null ? active.positionId() : null;
                        Long fromManagerId = active != null ? active.managerUserAccountId() : null;

                        LocalDate today = LocalDate.now(clock);
                        Instant now = Instant.now(clock);
                        String initialStatus;
                        if ("WARN".equals(sp.mutationEffect()) && sp.requireOverrideApproval()) {
                            initialStatus = "PENDING_APPROVAL";
                        } else if (!request.effectiveDate().isAfter(today)) {
                            initialStatus = "APPLIED";
                        } else {
                            initialStatus = "SCHEDULED";
                        }

                        long id = repository.insert(
                                actor.tenantId(), emp.id(), mutationType, request.effectiveDate(),
                                fromCompanyId, request.toCompanyId(),
                                fromSiteId, request.toSiteId(),
                                fromUnitId, request.toUnitId(),
                                fromPositionId, request.toPositionId(),
                                fromManagerId, request.toManagerUserId(),
                                approvalPolicy, initialStatus, request.spOverrideReason(), request.notes(),
                                "APPLIED".equals(initialStatus) ? now : null, actor.userId());
                        MutationRequestRow created = repository.findById(actor.tenantId(), id).orElseThrow();
                        if ("APPLIED".equals(initialStatus)) {
                            applyEffects(created, actor.userId(), now);
                        }
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), emp.employerCompanyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "MUTATION_CREATED",
                                "mutation_request", String.valueOf(id),
                                null, Map.of("employmentId", emp.id(), "mutationType", mutationType, "status", initialStatus),
                                request.spOverrideReason(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(created), false);
                    }
            );
            return fromJson(result.responseBodyJson(), MutationRequestRow.class);
        });
    }

    public List<MutationRequestRow> list(HrisSessionPrincipal actor, Long employmentId, String status, int page, int size) {
        requireHrOrManager(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = Math.max(page, 0) * safeSize;
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), null, MODULE_CODE);
            return repository.list(actor.tenantId(), employmentId, status, safeSize, offset);
        });
    }

    public MutationRequestRow approvePending(
            HrisSessionPrincipal actor,
            long id,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            MutationRequestRow existing = repository.findById(actor.tenantId(), id)
                    .orElseThrow(() -> new ResourceNotFoundException("Data mutasi tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), existing.fromCompanyId(), MODULE_CODE);
            if (!"PENDING_APPROVAL".equals(existing.status())) {
                throw new ConflictException("MUTATION_NOT_PENDING", "Hanya mutasi PENDING_APPROVAL yang dapat disetujui.");
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/mutations/" + id + "/approve",
                    String.valueOf(id),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        LocalDate today = LocalDate.now(clock);
                        Instant now = Instant.now(clock);
                        boolean applyNow = !existing.effectiveDate().isAfter(today);
                        String nextStatus = applyNow ? "APPLIED" : "SCHEDULED";
                        repository.updateStatus(actor.tenantId(), id, nextStatus, applyNow ? now : null, null, actor.userId());
                        if (applyNow) {
                            applyEffects(existing, actor.userId(), now);
                        }
                        MutationRequestRow updated = repository.findById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), existing.toCompanyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "MUTATION_APPROVED",
                                "mutation_request", String.valueOf(id),
                                Map.of("status", existing.status()), Map.of("status", updated.status()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), MutationRequestRow.class);
        });
    }

    public MutationRequestRow cancel(
            HrisSessionPrincipal actor,
            long id,
            CancelMutationRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            MutationRequestRow existing = repository.findById(actor.tenantId(), id)
                    .orElseThrow(() -> new ResourceNotFoundException("Data mutasi tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), existing.fromCompanyId(), MODULE_CODE);
            if (!"SCHEDULED".equals(existing.status()) && !"PENDING_APPROVAL".equals(existing.status())) {
                throw new ConflictException("MUTATION_CANNOT_CANCEL", "Mutasi berstatus " + existing.status() + " tidak dapat dibatalkan.");
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/mutations/" + id + "/cancel",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.updateStatus(actor.tenantId(), id, "CANCELLED", null, request.reason().trim(), actor.userId());
                        MutationRequestRow updated = repository.findById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), existing.fromCompanyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "MUTATION_CANCELLED",
                                "mutation_request", String.valueOf(id),
                                Map.of("status", existing.status()), Map.of("status", updated.status()),
                                request.reason().trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), MutationRequestRow.class);
        });
    }

    public int applyScheduledForTenant(long tenantId, LocalDate today, Instant now) {
        List<MutationRequestRow> due = repository.findDueScheduled(tenantId, today);
        int applied = 0;
        for (MutationRequestRow row : due) {
            repository.updateStatus(tenantId, row.id(), "APPLIED", now, null, 0L);
            applyEffects(row, 0L, now);
            applied++;
        }
        return applied;
    }

    public int reroutePendingApprovalsForDepartingManager(long tenantId, long departingManagerUserId, long fallbackUserId, long actorId) {
        return repository.rerouteAllPendingApprovalsFromManager(tenantId, departingManagerUserId, fallbackUserId, actorId);
    }

    private void applyEffects(MutationRequestRow row, long actorId, Instant now) {
        if ("CROSS_COMPANY".equals(row.mutationType())) {
            repository.updateEmploymentEmployerCompany(row.tenantId(), row.employmentId(), row.toCompanyId(), actorId);
        }
        // Mid-month assignment split (H-06)
        employeeRepository.findActivePrimaryAssignment(row.tenantId(), row.employmentId()).ifPresentOrElse(active -> {
            LocalDate endOld = row.effectiveDate().minusDays(1);
            if (endOld.isBefore(active.validFrom())) {
                endOld = active.validFrom();
            }
            employeeRepository.endActiveAssignments(row.tenantId(), row.employmentId(), endOld, actorId, now);
            employeeRepository.insertAssignment(
                    row.tenantId(),
                    row.employmentId(),
                    row.toCompanyId(),
                    row.toSiteId() != null ? row.toSiteId() : active.siteId(),
                    row.toUnitId() != null ? row.toUnitId() : active.unitId(),
                    row.toPositionId() != null ? row.toPositionId() : active.positionId(),
                    row.toManagerUserId() != null ? row.toManagerUserId() : active.managerUserAccountId(),
                    "ACTIVE",
                    row.effectiveDate(),
                    null,
                    actorId,
                    now
            );
        }, () -> employeeRepository.insertAssignment(
                row.tenantId(),
                row.employmentId(),
                row.toCompanyId(),
                row.toSiteId(),
                row.toUnitId(),
                row.toPositionId(),
                row.toManagerUserId(),
                "ACTIVE",
                row.effectiveDate(),
                null,
                actorId,
                now
        ));

        // Reroute pending approval queue (P-09)
        if ("REROUTE_TO_NEW_MANAGER".equals(row.pendingApprovalPolicy())
                && row.fromManagerUserId() != null
                && row.toManagerUserId() != null
                && !row.fromManagerUserId().equals(row.toManagerUserId())) {
            repository.reroutePendingApprovalsForEmployee(
                    row.tenantId(), row.employmentId(), row.fromManagerUserId(), row.toManagerUserId(), actorId);
        }
    }

    private static void requireHrAdmin(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> "HR_ADMIN".equals(r) || "SYSTEM_ADMIN".equals(r))) {
            throw new AccessDeniedException("Hanya HR Admin atau System Admin yang dapat mengelola mutasi.");
        }
    }

    private static void requireHrOrManager(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> Set.of("HR_ADMIN", "SYSTEM_ADMIN", "MANAGER").contains(r))) {
            throw new AccessDeniedException("Akses modul mutasi ditolak.");
        }
    }

    private static String primaryRole(HrisSessionPrincipal actor) {
        return actor.roles().isEmpty() ? "UNKNOWN" : actor.roles().getFirst();
    }

    private static String correlationId() {
        String id = MDC.get(CorrelationIdFilter.MDC_KEY);
        return id != null ? id : UUID.randomUUID().toString();
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("Gagal serialisasi JSON.", ex);
        }
    }

    private <T> T fromJson(String json, Class<T> clazz) {
        try {
            return objectMapper.readValue(json, clazz);
        } catch (Exception ex) {
            throw new IllegalStateException("Gagal deserialisasi JSON.", ex);
        }
    }
}
