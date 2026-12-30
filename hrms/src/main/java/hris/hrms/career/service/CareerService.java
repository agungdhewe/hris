package hris.hrms.career.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditEventRequest.ActorType;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.career.domain.CareerModels.CareerHistoryRow;
import hris.hrms.career.dto.CareerDtos.CancelCareerRequest;
import hris.hrms.career.dto.CareerDtos.CreateCareerChangeRequest;
import hris.hrms.career.repository.CareerRepository;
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
public class CareerService {

    private static final String MODULE_CODE = "career";
    private static final Set<String> ALLOWED_CHANGE_TYPES = Set.of(
            "HIRE", "PROMOTION", "DEMOTION", "ACTING", "CONTRACT_RENEWAL", "GRADE_CHANGE", "STATUS_CHANGE", "SALARY_ADJUSTMENT"
    );

    private final CareerRepository repository;
    private final EmployeeRepository employeeRepository;
    private final DisciplinaryService disciplinaryService;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public CareerService(
            CareerRepository repository,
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

    public CareerHistoryRow create(
            HrisSessionPrincipal actor,
            CreateCareerChangeRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        String changeType = request.changeType().trim().toUpperCase();
        if (!ALLOWED_CHANGE_TYPES.contains(changeType)) {
            throw new IllegalArgumentException("Jenis perubahan karier tidak valid: " + changeType);
        }

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            EmploymentRow emp = employeeRepository.findEmploymentById(actor.tenantId(), request.employmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Data employment tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), emp.employerCompanyId(), MODULE_CODE);

            if (request.effectiveDate().isBefore(emp.joinDate())) {
                throw new IllegalArgumentException("effective_date tidak boleh lebih awal dari join_date karyawan.");
            }

            ActiveSpEffectSummary sp = disciplinaryService.getActiveEffectsInTransaction(
                    actor.tenantId(), emp.id(), request.effectiveDate());
            String relevantEffect = "SALARY_ADJUSTMENT".equals(changeType) ? sp.salaryEffect() : sp.promotionEffect();
            if ("PROMOTION".equals(changeType) || "ACTING".equals(changeType) || "GRADE_CHANGE".equals(changeType) || "SALARY_ADJUSTMENT".equals(changeType)) {
                if ("BLOCK".equals(relevantEffect)) {
                    throw new ConflictException("SP_ACTIVE_BLOCKED",
                            "Perubahan karier diblokir oleh SP aktif (" + sp.highestLevelCode() + ").");
                }
                if ("WARN".equals(relevantEffect) && (request.spOverrideReason() == null || request.spOverrideReason().isBlank())) {
                    throw new IllegalArgumentException(
                            "Karyawan memiliki SP aktif (" + sp.highestLevelCode() + "). Alasan override SP wajib diisi.");
                }
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/career",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        AssignmentRow activeAssign = employeeRepository.findActivePrimaryAssignment(actor.tenantId(), emp.id())
                                .orElse(null);
                        int seq = repository.nextSequenceNo(actor.tenantId(), emp.id());
                        LocalDate today = LocalDate.now(clock);
                        Instant now = Instant.now(clock);

                        String initialStatus;
                        if ("WARN".equals(relevantEffect) && sp.requireOverrideApproval()) {
                            initialStatus = "PENDING_APPROVAL";
                        } else if (!request.effectiveDate().isAfter(today)) {
                            initialStatus = "APPLIED";
                        } else {
                            initialStatus = "SCHEDULED";
                        }

                        long id = repository.insert(
                                actor.tenantId(),
                                emp.employerCompanyId(),
                                emp.id(),
                                seq,
                                changeType,
                                request.effectiveDate(),
                                activeAssign != null ? activeAssign.unitId() : null,
                                request.newUnitId(),
                                activeAssign != null ? activeAssign.positionId() : null,
                                request.newPositionId(),
                                null,
                                request.newGrade(),
                                emp.employmentType(),
                                request.newEmploymentType(),
                                request.skNumber(),
                                request.skDocId(),
                                initialStatus,
                                request.spOverrideReason(),
                                request.notes(),
                                "APPLIED".equals(initialStatus) ? now : null,
                                actor.userId()
                        );

                        CareerHistoryRow created = repository.findById(actor.tenantId(), id).orElseThrow();
                        if ("APPLIED".equals(initialStatus)) {
                            applyEffectsToEmployment(created, actor.userId(), now);
                        }

                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), emp.employerCompanyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "CAREER_CREATED",
                                "career_history", String.valueOf(id),
                                null, Map.of("employmentId", emp.id(), "changeType", changeType, "status", initialStatus, "sequenceNo", seq),
                                request.spOverrideReason(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(created), false);
                    }
            );
            return fromJson(result.responseBodyJson(), CareerHistoryRow.class);
        });
    }

    public List<CareerHistoryRow> list(
            HrisSessionPrincipal actor,
            Long companyId,
            Long employmentId,
            String status,
            int page,
            int size
    ) {
        requireHrOrManager(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = Math.max(page, 0) * safeSize;
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), companyId, MODULE_CODE);
            return repository.list(actor.tenantId(), companyId, employmentId, status, safeSize, offset);
        });
    }

    public CareerHistoryRow approvePending(
            HrisSessionPrincipal actor,
            long id,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            CareerHistoryRow existing = repository.findById(actor.tenantId(), id)
                    .orElseThrow(() -> new ResourceNotFoundException("Riwayat karier tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), existing.companyId(), MODULE_CODE);
            if (!"PENDING_APPROVAL".equals(existing.status())) {
                throw new ConflictException("CAREER_NOT_PENDING", "Hanya karier berstatus PENDING_APPROVAL yang dapat disetujui.");
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/career/" + id + "/approve",
                    String.valueOf(id),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        LocalDate today = LocalDate.now(clock);
                        Instant now = Instant.now(clock);
                        boolean applyNow = !existing.effectiveDate().isAfter(today);
                        String nextStatus = applyNow ? "APPLIED" : "SCHEDULED";
                        repository.updateStatus(actor.tenantId(), id, nextStatus, applyNow ? now : null, null, actor.userId());
                        if (applyNow) {
                            applyEffectsToEmployment(existing, actor.userId(), now);
                        }
                        CareerHistoryRow updated = repository.findById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), existing.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "CAREER_APPROVED",
                                "career_history", String.valueOf(id),
                                Map.of("status", existing.status()), Map.of("status", updated.status()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), CareerHistoryRow.class);
        });
    }

    public CareerHistoryRow cancel(
            HrisSessionPrincipal actor,
            long id,
            CancelCareerRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            CareerHistoryRow existing = repository.findById(actor.tenantId(), id)
                    .orElseThrow(() -> new ResourceNotFoundException("Riwayat karier tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), existing.companyId(), MODULE_CODE);
            if (!"SCHEDULED".equals(existing.status()) && !"PENDING_APPROVAL".equals(existing.status())) {
                throw new ConflictException("CAREER_CANNOT_CANCEL", "Karier berstatus " + existing.status() + " tidak dapat dibatalkan.");
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/career/" + id + "/cancel",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.updateStatus(actor.tenantId(), id, "CANCELLED", null, request.reason().trim(), actor.userId());
                        CareerHistoryRow updated = repository.findById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), existing.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "CAREER_CANCELLED",
                                "career_history", String.valueOf(id),
                                Map.of("status", existing.status()), Map.of("status", updated.status()),
                                request.reason().trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), CareerHistoryRow.class);
        });
    }

    public int applyScheduledForTenant(long tenantId, LocalDate today, Instant now) {
        List<CareerHistoryRow> due = repository.findDueScheduled(tenantId, today);
        int applied = 0;
        for (CareerHistoryRow row : due) {
            repository.updateStatus(tenantId, row.id(), "APPLIED", now, null, 0L);
            applyEffectsToEmployment(row, 0L, now);
            applied++;
        }
        return applied;
    }

    private void applyEffectsToEmployment(CareerHistoryRow row, long actorId, Instant now) {
        if (row.newEmploymentType() != null && !row.newEmploymentType().isBlank()) {
            repository.updateEmploymentType(row.tenantId(), row.employmentId(), row.newEmploymentType(), actorId);
        }
        if (row.newUnitId() != null || row.newPositionId() != null) {
            employeeRepository.findActivePrimaryAssignment(row.tenantId(), row.employmentId()).ifPresent(active -> {
                LocalDate endOld = row.effectiveDate().minusDays(1);
                if (endOld.isBefore(active.validFrom())) {
                    endOld = active.validFrom();
                }
                employeeRepository.endActiveAssignments(row.tenantId(), row.employmentId(), endOld, actorId, now);
                employeeRepository.insertAssignment(
                        row.tenantId(),
                        row.employmentId(),
                        active.workCompanyId(),
                        active.siteId(),
                        row.newUnitId() != null ? row.newUnitId() : active.unitId(),
                        row.newPositionId() != null ? row.newPositionId() : active.positionId(),
                        active.managerUserAccountId(),
                        active.status(),
                        row.effectiveDate(),
                        null,
                        actorId,
                        now
                );
            });
        }
    }

    private static void requireHrAdmin(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> "HR_ADMIN".equals(r) || "SYSTEM_ADMIN".equals(r))) {
            throw new AccessDeniedException("Hanya HR Admin atau System Admin yang dapat mengelola perubahan karier.");
        }
    }

    private static void requireHrOrManager(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> Set.of("HR_ADMIN", "SYSTEM_ADMIN", "MANAGER").contains(r))) {
            throw new AccessDeniedException("Akses modul karier ditolak.");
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
