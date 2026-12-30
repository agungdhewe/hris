package hris.hrms.disciplinary.service;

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
import hris.hrms.disciplinary.domain.DisciplinaryModels.DisciplinaryPolicySnapshot;
import hris.hrms.disciplinary.domain.DisciplinaryModels.DisciplinaryRecordRow;
import hris.hrms.disciplinary.dto.DisciplinaryDtos.IssueDisciplinaryRequest;
import hris.hrms.disciplinary.dto.DisciplinaryDtos.RevokeDisciplinaryRequest;
import hris.hrms.disciplinary.repository.DisciplinaryRepository;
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
public class DisciplinaryService {

    private static final String MODULE_CODE = "disciplinary";

    private final DisciplinaryRepository repository;
    private final EmployeeRepository employeeRepository;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DisciplinaryService(
            DisciplinaryRepository repository,
            EmployeeRepository employeeRepository,
            TenantRlsService tenantRlsService,
            ModuleAccessService moduleAccessService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.employeeRepository = Objects.requireNonNull(employeeRepository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public DisciplinaryRecordRow issue(
            HrisSessionPrincipal actor,
            IssueDisciplinaryRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireEmployerHrAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            EmploymentRow emp = employeeRepository.findEmploymentById(actor.tenantId(), request.employmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Data employment tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), emp.employerCompanyId(), MODULE_CODE);

            DisciplinaryPolicySnapshot policy = repository.findPolicyById(actor.tenantId(), request.policyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Kebijakan level SP tidak ditemukan."));
            if (policy.companyId() != null && !policy.companyId().equals(emp.employerCompanyId())) {
                throw new ConflictException("SP_POLICY_COMPANY_MISMATCH",
                        "Kebijakan SP bukan milik employer_company_id karyawan.");
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/disciplinary",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        LocalDate startDate = request.startDate() != null ? request.startDate() : request.issueDate();
                        LocalDate endDate = startDate.plusMonths(policy.validityMonths()).minusDays(1);
                        if (endDate.isBefore(startDate)) {
                            endDate = startDate;
                        }
                        long id = repository.insertRecord(
                                actor.tenantId(), emp.employerCompanyId(), emp.id(), policy.id(),
                                policy.levelCode(), request.issueDate(), startDate, endDate,
                                request.reason().trim(), request.evidenceDocId(), actor.userId());
                        DisciplinaryRecordRow created = repository.findById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), emp.employerCompanyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "DISCIPLINARY_ISSUED",
                                "disciplinary_record", String.valueOf(id),
                                null, Map.of("employmentId", emp.id(), "levelCode", policy.levelCode(), "endDate", endDate.toString()),
                                request.reason().trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(created), false);
                    }
            );
            return fromJson(result.responseBodyJson(), DisciplinaryRecordRow.class);
        });
    }

    public List<DisciplinaryRecordRow> list(
            HrisSessionPrincipal actor,
            Long employerCompanyId,
            Long employmentId,
            String status,
            int page,
            int size
    ) {
        requireEmployerHrAccess(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = Math.max(page, 0) * safeSize;
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), employerCompanyId, MODULE_CODE);
            return repository.list(actor.tenantId(), employerCompanyId, employmentId, status, safeSize, offset);
        });
    }

    public DisciplinaryRecordRow getById(HrisSessionPrincipal actor, long id) {
        requireEmployerHrAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            DisciplinaryRecordRow row = repository.findById(actor.tenantId(), id)
                    .orElseThrow(() -> new ResourceNotFoundException("Data SP tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), row.employerCompanyId(), MODULE_CODE);
            return row;
        });
    }

    public DisciplinaryRecordRow revoke(
            HrisSessionPrincipal actor,
            long id,
            RevokeDisciplinaryRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireEmployerHrAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            DisciplinaryRecordRow existing = repository.findById(actor.tenantId(), id)
                    .orElseThrow(() -> new ResourceNotFoundException("Data SP tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), existing.employerCompanyId(), MODULE_CODE);
            if (!"ACTIVE".equals(existing.status())) {
                throw new ConflictException("SP_NOT_ACTIVE", "Hanya SP berstatus ACTIVE yang dapat dicabut (REVOKED).");
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/disciplinary/" + id + "/revoke",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.markRevoked(actor.tenantId(), id, request.reason().trim(), actor.userId(), Instant.now(clock));
                        DisciplinaryRecordRow updated = repository.findById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), existing.employerCompanyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "DISCIPLINARY_REVOKED",
                                "disciplinary_record", String.valueOf(id),
                                Map.of("status", existing.status()),
                                Map.of("status", updated.status()),
                                request.reason().trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), DisciplinaryRecordRow.class);
        });
    }

    public ActiveSpEffectSummary getActiveEffectsInTransaction(long tenantId, long employmentId, LocalDate asOfDate) {
        return repository.findActiveEffectsForEmployment(tenantId, employmentId, asOfDate);
    }

    public int expirePastDueForTenant(long tenantId, LocalDate today) {
        return repository.expirePastDueRecords(tenantId, today);
    }

    private static void requireEmployerHrAccess(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> Set.of("HR_ADMIN", "SYSTEM_ADMIN").contains(r))) {
            throw new AccessDeniedException("Surat Peringatan (SP) hanya dapat diakses oleh HR Admin / System Admin entitas pemberi kerja.");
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
