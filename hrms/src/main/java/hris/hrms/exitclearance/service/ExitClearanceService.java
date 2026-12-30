package hris.hrms.exitclearance.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditEventRequest.ActorType;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.SessionRegistryService;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.common.idempotency.IdempotencyService.IdempotencyResult;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.employee.domain.EmployeeModels.EmploymentRow;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.exitclearance.domain.ExitClearanceModels.ExitCaseRow;
import hris.hrms.exitclearance.domain.ExitClearanceModels.ExitClearanceItemRow;
import hris.hrms.exitclearance.dto.ExitClearanceDtos.*;
import hris.hrms.exitclearance.repository.ExitClearanceRepository;
import hris.hrms.exitclearance.repository.ExitClearanceRepository.TemplateSnapshot;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.mutation.service.MutationService;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class ExitClearanceService {

    private static final String MODULE_CODE = "exit-clearance";
    private static final Set<String> ALLOWED_EXIT_TYPES = Set.of("RESIGNATION", "TERMINATION", "CONTRACT_END", "RETIREMENT", "DEATH");
    private static final Set<String> ALLOWED_ITEM_STATUS = Set.of("PENDING", "CLEARED", "WAIVED");

    private final ExitClearanceRepository repository;
    private final EmployeeRepository employeeRepository;
    private final MutationService mutationService;
    private final SessionRegistryService sessionRegistryService;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ExitClearanceService(
            ExitClearanceRepository repository,
            EmployeeRepository employeeRepository,
            MutationService mutationService,
            SessionRegistryService sessionRegistryService,
            TenantRlsService tenantRlsService,
            ModuleAccessService moduleAccessService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.employeeRepository = Objects.requireNonNull(employeeRepository);
        this.mutationService = Objects.requireNonNull(mutationService);
        this.sessionRegistryService = Objects.requireNonNull(sessionRegistryService);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public ExitCaseDetailResponse createExitCase(
            HrisSessionPrincipal actor,
            CreateExitCaseRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        String exitType = request.exitType().trim().toUpperCase();
        if (!ALLOWED_EXIT_TYPES.contains(exitType)) {
            throw new IllegalArgumentException("Jenis exit tidak valid: " + exitType);
        }

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            EmploymentRow emp = employeeRepository.findEmploymentById(actor.tenantId(), request.employmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Data employment tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), emp.employerCompanyId(), MODULE_CODE);

            if (repository.existsActiveExitCase(actor.tenantId(), emp.id())) {
                throw new ConflictException("EXIT_CASE_EXISTS", "Sudah terdapat kasus exit aktif untuk karyawan ini.");
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/exit-cases",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        BigDecimal negativeLeave = repository.findNegativeLeaveDays(actor.tenantId(), emp.id());
                        boolean hasNegative = negativeLeave.compareTo(BigDecimal.ZERO) > 0;

                        long caseId = repository.insertCase(
                                actor.tenantId(), emp.employerCompanyId(), emp.id(), exitType,
                                request.resignSubmittedDate(), request.lastWorkingDay(),
                                request.reason(), request.personalEmail(), request.personalEmailVerified(),
                                request.exitDocId(), hasNegative, negativeLeave, actor.userId());

                        List<TemplateSnapshot> templates = repository.findApplicableTemplates(actor.tenantId(), emp.employerCompanyId());
                        int idx = 0;
                        for (TemplateSnapshot tpl : templates) {
                            boolean isClient = "CLIENT".equalsIgnoreCase(tpl.unitCode())
                                    || "PERUSAHAAN_KLIEN".equalsIgnoreCase(tpl.unitCode())
                                    || "CLIENT_SUPERVISOR".equalsIgnoreCase(tpl.ownerRole());
                            repository.insertItem(
                                    actor.tenantId(), caseId, tpl.id(), tpl.itemName(),
                                    tpl.unitCode(), isClient, tpl.isMandatory(), ++idx, actor.userId());
                        }

                        ExitCaseDetailResponse detail = loadDetail(actor.tenantId(), caseId);
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), emp.employerCompanyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "EXIT_CASE_CREATED",
                                "exit_case", String.valueOf(caseId),
                                null, Map.of("employmentId", emp.id(), "exitType", exitType,
                                        "hasNegativeLeaveBalance", hasNegative, "itemCount", detail.items().size()),
                                request.reason(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(detail), false);
                    }
            );
            return fromJson(result.responseBodyJson(), ExitCaseDetailResponse.class);
        });
    }

    public List<ExitCaseRow> listCases(HrisSessionPrincipal actor, Long companyId, String status, int page, int size) {
        requireHrOrPic(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = Math.max(page, 0) * safeSize;
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), companyId, MODULE_CODE);
            return repository.listCases(actor.tenantId(), companyId, status, safeSize, offset);
        });
    }

    public ExitCaseDetailResponse getCase(HrisSessionPrincipal actor, long caseId) {
        requireHrOrPic(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            ExitCaseDetailResponse detail = loadDetail(actor.tenantId(), caseId);
            moduleAccessService.requireModuleEnabled(actor.tenantId(), detail.exitCase().companyId(), MODULE_CODE);
            return detail;
        });
    }

    public ExitClearanceItemRow updateItem(
            HrisSessionPrincipal actor,
            long caseId,
            long itemId,
            UpdateClearanceItemRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrOrPic(actor);
        String nextStatus = request.status().trim().toUpperCase();
        if (!ALLOWED_ITEM_STATUS.contains(nextStatus)) {
            throw new IllegalArgumentException("Status item exit clearance tidak valid: " + nextStatus);
        }
        if ("WAIVED".equals(nextStatus) && (request.waivedReason() == null || request.waivedReason().isBlank())) {
            throw new IllegalArgumentException("Alasan wajib diisi saat melakukan WAIVED pada item exit clearance.");
        }

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            ExitCaseRow exitCase = repository.findCaseById(actor.tenantId(), caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Kasus exit tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), exitCase.companyId(), MODULE_CODE);
            if ("CLOSED".equals(exitCase.status()) || "CANCELLED".equals(exitCase.status())) {
                throw new ConflictException("EXIT_CASE_FINAL", "Kasus exit sudah berstatus " + exitCase.status());
            }
            ExitClearanceItemRow item = repository.findItemById(actor.tenantId(), itemId)
                    .filter(i -> i.exitCaseId() == caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Item exit clearance tidak ditemukan."));

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "PATCH /api/v1/exit-cases/" + caseId + "/items/" + itemId,
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        boolean cleared = "CLEARED".equals(nextStatus) || "WAIVED".equals(nextStatus);
                        repository.updateItem(
                                actor.tenantId(), itemId, nextStatus,
                                "WAIVED".equals(nextStatus) ? request.waivedReason().trim() : null,
                                cleared ? actor.userId() : null,
                                cleared ? Instant.now(clock) : null,
                                request.notes(),
                                actor.userId());
                        int pendingMandatory = repository.countPendingMandatoryItems(actor.tenantId(), caseId);
                        repository.updateCaseStatus(
                                actor.tenantId(), caseId,
                                pendingMandatory == 0 ? "READY_TO_CLOSE" : "CLEARANCE_IN_PROGRESS",
                                actor.userId());
                        ExitClearanceItemRow updated = repository.findItemById(actor.tenantId(), itemId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), exitCase.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "EXIT_CLEARANCE_ITEM_UPDATED",
                                "exit_clearance_item", String.valueOf(itemId),
                                Map.of("status", item.status()), Map.of("status", updated.status()),
                                request.waivedReason(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), ExitClearanceItemRow.class);
        });
    }

    public ExitCaseRow closeCase(
            HrisSessionPrincipal actor,
            long caseId,
            CloseExitCaseRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            ExitCaseRow exitCase = repository.findCaseById(actor.tenantId(), caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Kasus exit tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), exitCase.companyId(), MODULE_CODE);
            if ("CLOSED".equals(exitCase.status()) || "CANCELLED".equals(exitCase.status())) {
                throw new ConflictException("EXIT_CASE_FINAL", "Kasus exit sudah berstatus " + exitCase.status());
            }

            int pendingMandatory = repository.countPendingMandatoryItems(actor.tenantId(), caseId);
            boolean hasOverride = request != null && request.overrideReason() != null && !request.overrideReason().isBlank();
            if (pendingMandatory > 0) {
                if (!hasOverride) {
                    throw new ConflictException("EXIT_CLEARANCE_HARD_BLOCK",
                            "Masih terdapat " + pendingMandatory + " item clearance wajib yang PENDING (HARD_BLOCK).");
                }
                if (!actor.roles().contains("SYSTEM_ADMIN")) {
                    throw new AccessDeniedException("Override darurat exit clearance hanya diperbolehkan untuk SYSTEM_ADMIN.");
                }
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/exit-cases/" + caseId + "/close",
                    toJson(request != null ? request : new CloseExitCaseRequest(null, null)),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Instant now = Instant.now(clock);
                        repository.markCaseClosed(
                                actor.tenantId(), caseId,
                                hasOverride ? request.overrideReason().trim() : null,
                                hasOverride ? actor.userId() : null,
                                now, actor.userId());
                        revokeEmployeeAccessInTransaction(
                                exitCase,
                                request != null ? request.fallbackApproverUserId() : null,
                                actor.userId(),
                                now);

                        ExitCaseRow updated = repository.findCaseById(actor.tenantId(), caseId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), exitCase.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, hasOverride ? "EXIT_CASE_FORCE_CLOSED" : "EXIT_CASE_CLOSED",
                                "exit_case", String.valueOf(caseId),
                                Map.of("status", exitCase.status()), Map.of("status", updated.status()),
                                hasOverride ? request.overrideReason().trim() : null,
                                ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), ExitCaseRow.class);
        });
    }

    public ExitCaseRow withdrawResign(
            HrisSessionPrincipal actor,
            long caseId,
            CancelExitCaseRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            ExitCaseRow exitCase = repository.findCaseById(actor.tenantId(), caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Kasus exit tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), exitCase.companyId(), MODULE_CODE);
            if ("CLOSED".equals(exitCase.status()) || "CANCELLED".equals(exitCase.status())) {
                throw new ConflictException("EXIT_CANNOT_WITHDRAW", "Kasus exit berstatus " + exitCase.status() + " tidak dapat dibatalkan.");
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/exit-cases/" + caseId + "/withdraw",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.markCaseCancelled(actor.tenantId(), caseId, Instant.now(clock), request.reason().trim(), actor.userId());
                        ExitCaseRow updated = repository.findCaseById(actor.tenantId(), caseId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), exitCase.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "EXIT_CASE_WITHDRAWN",
                                "exit_case", String.valueOf(caseId),
                                Map.of("status", exitCase.status()), Map.of("status", updated.status()),
                                request.reason().trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), ExitCaseRow.class);
        });
    }

    public boolean isFinalPayrollBlockedInTransaction(long tenantId, long employmentId) {
        return repository.hasBlockingExitClearance(tenantId, employmentId);
    }

    public int revokeExpiredAccessForTenant(long tenantId, LocalDate today, Instant now) {
        List<ExitCaseRow> due = repository.findDueForAccessRevocation(tenantId, today);
        int count = 0;
        for (ExitCaseRow exitCase : due) {
            revokeEmployeeAccessInTransaction(exitCase, null, 0L, now);
            count++;
        }
        return count;
    }

    private void revokeEmployeeAccessInTransaction(ExitCaseRow exitCase, Long fallbackApproverUserId, long actorId, Instant now) {
        repository.markAccessRevoked(exitCase.tenantId(), exitCase.id(), now, actorId);
        EmploymentRow emp = employeeRepository.findEmploymentById(exitCase.tenantId(), exitCase.employmentId()).orElse(null);
        if (emp == null) {
            return;
        }
        String finalEmpStatus = "TERMINATION".equals(exitCase.exitType()) ? "TERMINATED" : "RESIGNED";
        employeeRepository.updateEmploymentStatus(exitCase.tenantId(), emp.id(), finalEmpStatus, exitCase.lastWorkingDay(), actorId, now);
        employeeRepository.endActiveAssignments(exitCase.tenantId(), emp.id(), exitCase.lastWorkingDay(), actorId, now);

        int activeOther = employeeRepository.countActiveEmploymentsForPerson(exitCase.tenantId(), emp.personId());
        employeeRepository.findUserAccountIdByPersonId(exitCase.tenantId(), emp.personId()).ifPresent(userId -> {
            if (activeOther == 0) {
                sessionRegistryService.revokeAllUserSessions(exitCase.tenantId(), userId);
            }
            repository.revokeActiveDelegations(exitCase.tenantId(), userId, actorId);
            if (fallbackApproverUserId != null) {
                mutationService.reroutePendingApprovalsForDepartingManager(
                        exitCase.tenantId(), userId, fallbackApproverUserId, actorId);
            }
        });
    }

    private ExitCaseDetailResponse loadDetail(long tenantId, long caseId) {
        ExitCaseRow exitCase = repository.findCaseById(tenantId, caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Kasus exit tidak ditemukan."));
        List<ExitClearanceItemRow> items = repository.listItemsByCase(tenantId, caseId);
        return new ExitCaseDetailResponse(exitCase, items);
    }

    private static void requireHrAdmin(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> "HR_ADMIN".equals(r) || "SYSTEM_ADMIN".equals(r))) {
            throw new AccessDeniedException("Hanya HR Admin atau System Admin yang dapat mengelola kasus exit.");
        }
    }

    private static void requireHrOrPic(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r ->
                Set.of("HR_ADMIN", "SYSTEM_ADMIN", "MANAGER", "UNIT_PIC", "CLIENT_SUPERVISOR").contains(r))) {
            throw new AccessDeniedException("Akses modul exit clearance ditolak.");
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
