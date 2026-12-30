package hris.hrms.onboarding.service;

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
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingCaseRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTaskRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTemplateItemRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTemplateRow;
import hris.hrms.onboarding.dto.OnboardingDtos.*;
import hris.hrms.onboarding.repository.OnboardingRepository;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class OnboardingService {

    private static final String MODULE_CODE = "onboarding";
    private static final Set<String> ALLOWED_TASK_STATUS = Set.of("PENDING", "IN_PROGRESS", "DONE", "WAIVED");

    private final OnboardingRepository repository;
    private final EmployeeRepository employeeRepository;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final SessionRegistryService sessionRegistryService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OnboardingService(
            OnboardingRepository repository,
            EmployeeRepository employeeRepository,
            TenantRlsService tenantRlsService,
            ModuleAccessService moduleAccessService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            SessionRegistryService sessionRegistryService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.employeeRepository = Objects.requireNonNull(employeeRepository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.sessionRegistryService = Objects.requireNonNull(sessionRegistryService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public OnboardingTemplateRow createTemplate(
            HrisSessionPrincipal actor,
            CreateTemplateRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), request.companyId(), MODULE_CODE);
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/onboarding/templates",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long tplId = repository.insertTemplate(
                                actor.tenantId(), request.companyId(), request.code().trim(),
                                request.name().trim(), request.employmentType(), actor.userId());
                        if (request.items() != null) {
                            int idx = 0;
                            for (TemplateItemInput item : request.items()) {
                                int sort = item.sortOrder() > 0 ? item.sortOrder() : ++idx;
                                repository.insertTemplateItem(
                                        actor.tenantId(), tplId, item.taskName().trim(), item.picUnitId(),
                                        item.picRole(), item.dueOffsetDays(), item.isMandatory(), sort, actor.userId());
                            }
                        }
                        OnboardingTemplateRow created = repository.findTemplateById(actor.tenantId(), tplId)
                                .orElseThrow(() -> new ResourceNotFoundException("Template tidak ditemukan."));
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), request.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "ONBOARDING_TEMPLATE_CREATED",
                                "onboarding_template", String.valueOf(tplId),
                                null, Map.of("code", created.code(), "name", created.name()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(created), false);
                    }
            );
            return fromJson(result.responseBodyJson(), OnboardingTemplateRow.class);
        });
    }

    public List<OnboardingTemplateRow> listTemplates(HrisSessionPrincipal actor) {
        requireHrOrPic(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), null, MODULE_CODE);
            return repository.listTemplates(actor.tenantId());
        });
    }

    public OnboardingCaseDetailResponse createCase(
            HrisSessionPrincipal actor,
            CreateOnboardingCaseRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            EmploymentRow emp = employeeRepository.findEmploymentById(actor.tenantId(), request.employmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Data employment tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), emp.employerCompanyId(), MODULE_CODE);

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/onboarding/cases",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Long templateId = request.templateId();
                        List<OnboardingTemplateItemRow> tplItems = List.of();
                        if (templateId != null) {
                            repository.findTemplateById(actor.tenantId(), templateId)
                                    .orElseThrow(() -> new ResourceNotFoundException("Template onboarding tidak ditemukan."));
                            tplItems = repository.listTemplateItems(actor.tenantId(), templateId);
                        }
                        long caseId = repository.insertCase(
                                actor.tenantId(), emp.employerCompanyId(), emp.id(),
                                templateId, request.startDate(), request.targetCompletionDate(), actor.userId());
                        for (OnboardingTemplateItemRow item : tplItems) {
                            LocalDate due = request.startDate().plusDays(item.dueOffsetDays());
                            repository.insertTask(
                                    actor.tenantId(), caseId, item.id(), item.taskName(), item.picUnitId(),
                                    item.picRole(), due, item.isMandatory(), item.sortOrder(), actor.userId());
                        }
                        OnboardingCaseDetailResponse detail = loadCaseDetail(actor.tenantId(), caseId);
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), emp.employerCompanyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "ONBOARDING_CASE_CREATED",
                                "onboarding_case", String.valueOf(caseId),
                                null, Map.of("employmentId", emp.id(), "taskCount", detail.tasks().size()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(detail), false);
                    }
            );
            return fromJson(result.responseBodyJson(), OnboardingCaseDetailResponse.class);
        });
    }

    public List<OnboardingCaseRow> listCases(HrisSessionPrincipal actor, Long companyId, String status, int page, int size) {
        requireHrOrPic(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = Math.max(page, 0) * safeSize;
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), companyId, MODULE_CODE);
            return repository.listCases(actor.tenantId(), companyId, status, safeSize, offset);
        });
    }

    public OnboardingCaseDetailResponse getCase(HrisSessionPrincipal actor, long caseId) {
        requireHrOrPic(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            OnboardingCaseDetailResponse detail = loadCaseDetail(actor.tenantId(), caseId);
            moduleAccessService.requireModuleEnabled(actor.tenantId(), detail.onboardingCase().companyId(), MODULE_CODE);
            return detail;
        });
    }

    public OnboardingTaskRow updateTask(
            HrisSessionPrincipal actor,
            long caseId,
            long taskId,
            UpdateOnboardingTaskRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrOrPic(actor);
        String nextStatus = request.status().trim().toUpperCase();
        if (!ALLOWED_TASK_STATUS.contains(nextStatus)) {
            throw new IllegalArgumentException("Status tugas onboarding tidak valid: " + nextStatus);
        }
        if ("WAIVED".equals(nextStatus) && (request.waivedReason() == null || request.waivedReason().isBlank())) {
            throw new IllegalArgumentException("Alasan wajib diisi saat melakukan WAIVED pada tugas onboarding.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            OnboardingCaseRow onboardingCase = repository.findCaseById(actor.tenantId(), caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Kasus onboarding tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), onboardingCase.companyId(), MODULE_CODE);
            if (!"IN_PROGRESS".equals(onboardingCase.status())) {
                throw new ConflictException("ONBOARDING_CLOSED", "Kasus onboarding sudah tidak dalam status IN_PROGRESS.");
            }
            OnboardingTaskRow task = repository.findTaskById(actor.tenantId(), taskId)
                    .filter(t -> t.caseId() == caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Tugas onboarding tidak ditemukan."));

            if (!isHrOrSystemAdmin(actor)) {
                Optional<Long> actorUnitId = repository.findActorActiveUnitId(actor.tenantId(), actor.userId());
                if (task.picUnitId() != null && (actorUnitId.isEmpty() || !task.picUnitId().equals(actorUnitId.get()))) {
                    throw new AccessDeniedException("Anda hanya dapat memperbarui tugas onboarding milik unit PIC Anda.");
                }
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "PATCH /api/v1/onboarding/cases/" + caseId + "/tasks/" + taskId,
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Instant now = Instant.now(clock);
                        boolean finished = "DONE".equals(nextStatus) || "WAIVED".equals(nextStatus);
                        repository.updateTask(
                                actor.tenantId(), taskId, nextStatus,
                                "WAIVED".equals(nextStatus) ? request.waivedReason().trim() : null,
                                finished ? actor.userId() : null,
                                finished ? now : null,
                                request.attachmentDocId(),
                                request.notes(),
                                actor.userId());
                        OnboardingTaskRow updated = repository.findTaskById(actor.tenantId(), taskId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), onboardingCase.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "ONBOARDING_TASK_UPDATED",
                                "onboarding_task", String.valueOf(taskId),
                                Map.of("status", task.status()),
                                Map.of("status", updated.status()),
                                request.waivedReason(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), OnboardingTaskRow.class);
        });
    }

    public OnboardingCaseRow completeCase(
            HrisSessionPrincipal actor,
            long caseId,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            OnboardingCaseRow onboardingCase = repository.findCaseById(actor.tenantId(), caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Kasus onboarding tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), onboardingCase.companyId(), MODULE_CODE);
            if (!"IN_PROGRESS".equals(onboardingCase.status())) {
                throw new ConflictException("ONBOARDING_INVALID_STATE", "Kasus onboarding sudah berstatus " + onboardingCase.status());
            }
            int incompleteMandatory = repository.countIncompleteMandatoryTasks(actor.tenantId(), caseId);
            if (incompleteMandatory > 0) {
                throw new ConflictException("ONBOARDING_MANDATORY_INCOMPLETE",
                        "Masih terdapat " + incompleteMandatory + " tugas wajib yang belum DONE atau WAIVED.");
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/onboarding/cases/" + caseId + "/complete",
                    String.valueOf(caseId),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.markCaseCompleted(actor.tenantId(), caseId, Instant.now(clock), actor.userId());
                        OnboardingCaseRow updated = repository.findCaseById(actor.tenantId(), caseId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), onboardingCase.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "ONBOARDING_COMPLETED",
                                "onboarding_case", String.valueOf(caseId),
                                Map.of("status", onboardingCase.status()),
                                Map.of("status", updated.status()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), OnboardingCaseRow.class);
        });
    }

    public OnboardingCaseRow cancelCase(
            HrisSessionPrincipal actor,
            long caseId,
            CancelOnboardingRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            OnboardingCaseRow onboardingCase = repository.findCaseById(actor.tenantId(), caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Kasus onboarding tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), onboardingCase.companyId(), MODULE_CODE);
            if ("CANCELLED".equals(onboardingCase.status())) {
                throw new ConflictException("ONBOARDING_ALREADY_CANCELLED", "Kasus onboarding sudah dibatalkan.");
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/onboarding/cases/" + caseId + "/cancel",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Instant now = Instant.now(clock);
                        repository.markCaseCancelled(actor.tenantId(), caseId, now, request.reason().trim(), actor.userId());
                        EmploymentRow emp = employeeRepository.findEmploymentById(actor.tenantId(), onboardingCase.employmentId())
                                .orElseThrow();
                        employeeRepository.updateEmploymentStatus(actor.tenantId(), emp.id(), "TERMINATED", LocalDate.ofInstant(now, clock.getZone()), actor.userId(), now);
                        employeeRepository.findUserAccountIdByPersonId(actor.tenantId(), emp.personId()).ifPresent(userId -> {
                            employeeRepository.updateUserAccountStatusByPerson(actor.tenantId(), emp.personId(), "DISABLED", actor.userId(), now);
                            sessionRegistryService.revokeAllUserSessions(actor.tenantId(), userId);
                        });
                        OnboardingCaseRow updated = repository.findCaseById(actor.tenantId(), caseId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), onboardingCase.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "ONBOARDING_CANCELLED",
                                "onboarding_case", String.valueOf(caseId),
                                Map.of("status", onboardingCase.status()),
                                Map.of("status", updated.status()),
                                request.reason().trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), OnboardingCaseRow.class);
        });
    }

    private OnboardingCaseDetailResponse loadCaseDetail(long tenantId, long caseId) {
        OnboardingCaseRow onboardingCase = repository.findCaseById(tenantId, caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Kasus onboarding tidak ditemukan."));
        List<OnboardingTaskRow> tasks = repository.listTasksByCase(tenantId, caseId);
        return new OnboardingCaseDetailResponse(onboardingCase, tasks);
    }

    private static void requireHrAdmin(HrisSessionPrincipal actor) {
        if (!isHrOrSystemAdmin(actor)) {
            throw new AccessDeniedException("Hanya HR Admin atau System Admin yang dapat melakukan aksi onboarding ini.");
        }
    }

    private static void requireHrOrPic(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r ->
                Set.of("HR_ADMIN", "SYSTEM_ADMIN", "MANAGER", "UNIT_PIC").contains(r))) {
            throw new AccessDeniedException("Akses modul onboarding ditolak.");
        }
    }

    private static boolean isHrOrSystemAdmin(HrisSessionPrincipal actor) {
        return actor != null && actor.roles().stream().anyMatch(r -> "HR_ADMIN".equals(r) || "SYSTEM_ADMIN".equals(r));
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
