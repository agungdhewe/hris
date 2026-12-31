package hris.hrms.compensation.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditEventRequest.ActorType;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.common.idempotency.IdempotencyService.IdempotencyResult;
import hris.hrms.compensation.domain.CompensationModels.CompensationAssignmentRow;
import hris.hrms.compensation.domain.CompensationModels.PayrollComponentRow;
import hris.hrms.compensation.dto.CompensationDtos.*;
import hris.hrms.compensation.repository.CompensationRepository;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.disciplinary.domain.DisciplinaryModels.ActiveSpEffectSummary;
import hris.hrms.disciplinary.service.DisciplinaryService;
import hris.hrms.employee.domain.EmployeeModels.EmploymentRow;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class CompensationService {

    private static final String MODULE_CODE = "compensation-benefit";
    private static final Set<String> ALLOWED_CATEGORIES = Set.of(
            "FIXED_EARNING", "VARIABLE_EARNING", "STATUTORY_DEDUCTION", "OTHER_DEDUCTION"
    );

    private final CompensationRepository repository;
    private final EmployeeRepository employeeRepository;
    private final DisciplinaryService disciplinaryService;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public CompensationService(
            CompensationRepository repository,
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

    /**
     * Membuat master komponen gaji/potongan baru untuk suatu perusahaan.
     *
     * @param actor          pengguna berwenang payroll/HR
     * @param request        definisi komponen (kode, kategori, perilaku pajak, prioritas potongan)
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ipAddress      IP klien
     * @param userAgent      User-Agent klien
     * @return komponen payroll yang tersimpan
     * @throws IllegalArgumentException jika kategori komponen tidak valid
     */
    public PayrollComponentRow createComponent(
            HrisSessionPrincipal actor,
            CreatePayrollComponentRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollAccess(actor);
        String category = request.category().trim().toUpperCase();
        if (!ALLOWED_CATEGORIES.contains(category)) {
            throw new IllegalArgumentException("Kategori komponen payroll tidak valid: " + category);
        }
        String taxDeductionType = request.taxDeductionType() != null ? request.taxDeductionType().trim().toUpperCase() : "NONE";
        String halfDayLeaveRule = request.halfDayLeaveRule() != null ? request.halfDayLeaveRule().trim().toUpperCase() : "FULL";
        String sourceType = request.sourceType() != null ? request.sourceType().trim().toUpperCase() : "FIXED";

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), request.companyId(), MODULE_CODE);
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/compensation/components",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long id = repository.insertComponent(
                                actor.tenantId(), request.companyId(), request.componentCode().trim().toUpperCase(),
                                request.name().trim(), category, request.isProrated(), request.isTaxable(),
                                request.taxMethodOverride(), taxDeductionType, request.isBpjsBasis(),
                                halfDayLeaveRule, request.priorityOrder(), sourceType, actor.userId());
                        PayrollComponentRow created = repository.findComponentById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), request.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_COMPONENT_CREATED",
                                "payroll_component", String.valueOf(id),
                                null, Map.of("code", created.componentCode(), "category", created.category()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(created), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollComponentRow.class);
        });
    }

    public List<PayrollComponentRow> listComponents(HrisSessionPrincipal actor, Long companyId, boolean activeOnly) {
        requirePayrollReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), companyId, MODULE_CODE);
            return repository.listComponents(actor.tenantId(), companyId, activeOnly);
        });
    }

    public void deactivateComponent(
            HrisSessionPrincipal actor,
            long componentId,
            boolean hardDeleteAttempt,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollAccess(actor);
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollComponentRow existing = repository.findComponentById(actor.tenantId(), componentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Komponen payroll tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), existing.companyId(), MODULE_CODE);
            if (hardDeleteAttempt && repository.isComponentReferenced(actor.tenantId(), componentId)) {
                throw new ConflictException("COMPONENT_IN_USE",
                        "Komponen sudah dipakai dalam kompensasi/payroll; gunakan NON_AKTIF sebagai gantinya.");
            }
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/compensation/components/" + componentId + "/deactivate",
                    String.valueOf(componentId),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.deactivateComponent(actor.tenantId(), componentId, actor.userId());
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), existing.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_COMPONENT_DEACTIVATED",
                                "payroll_component", String.valueOf(componentId),
                                Map.of("isActive", true), Map.of("isActive", false),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, "{}", false);
                    }
            );
            return null;
        });
    }

    /**
     * Menetapkan nominal komponen kompensasi effective-dated untuk seorang karyawan,
     * dengan validasi lock periode payroll ({@code P-08}) dan dampak SP aktif ({@code P-10}).
     *
     * @param actor          pengguna berwenang
     * @param request        data komponen, nominal non-negatif, tanggal efektif, dan alasan override SP bila {@code WARN}
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ipAddress      IP klien
     * @param userAgent      User-Agent klien
     * @return baris {@link CompensationAssignmentRow} yang tersimpan
     * @throws ConflictException        jika periode sudah {@code LOCKED}/{@code CLOSED} atau diblokir SP aktif
     * @throws IllegalArgumentException jika nominal negatif atau alasan override SP {@code WARN} kosong
     */
    public CompensationAssignmentRow assignCompensation(
            HrisSessionPrincipal actor,
            CreateCompensationAssignmentRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollAccess(actor);
        if (request.amount().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Nominal kompensasi tidak boleh negatif.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            EmploymentRow emp = employeeRepository.findEmploymentById(actor.tenantId(), request.employmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Data employment tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), emp.employerCompanyId(), MODULE_CODE);

            PayrollComponentRow comp = repository.findComponentById(actor.tenantId(), request.payrollComponentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Komponen payroll tidak ditemukan."));

            // Guardrail P-08: cegah perubahan kompensasi mundur pada periode yang sudah LOCKED/CLOSED
            if (repository.hasLockedOrPaidPeriodContaining(actor.tenantId(), emp.employerCompanyId(), request.effectiveDate())) {
                throw new ConflictException("PERIOD_LOCKED",
                        "Tidak dapat mengubah kompensasi pada periode payroll yang sudah LOCKED/CLOSED.");
            }

            // Guardrail P-10: cek dampak SP aktif hanya pada komponen penghasilan (earning)
            if ("FIXED_EARNING".equals(comp.category()) || "VARIABLE_EARNING".equals(comp.category())) {
                ActiveSpEffectSummary sp = disciplinaryService.getActiveEffectsInTransaction(
                        actor.tenantId(), emp.id(), request.effectiveDate());
                if ("BLOCK".equals(sp.salaryEffect())) {
                    throw new ConflictException("SP_ACTIVE_BLOCKED",
                            "Kenaikan/penetapan kompensasi diblokir oleh SP aktif (" + sp.highestLevelCode() + ").");
                }
                if ("WARN".equals(sp.salaryEffect()) && (request.spOverrideReason() == null || request.spOverrideReason().isBlank())) {
                    throw new IllegalArgumentException(
                            "Karyawan memiliki SP aktif (" + sp.highestLevelCode() + "). Alasan override SP wajib diisi.");
                }
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/compensation/assignments",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        String source = request.source() != null && !request.source().isBlank() ? request.source().trim().toUpperCase() : "MANUAL";
                        long id = repository.insertAssignment(
                                actor.tenantId(), emp.id(), comp.id(), request.amount(),
                                request.effectiveDate(), request.endDate(), source,
                                request.reason(), request.spOverrideReason(), actor.userId());
                        CompensationAssignmentRow created = repository.findAssignmentById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), emp.employerCompanyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "COMPENSATION_ASSIGNED",
                                "compensation_assignment", String.valueOf(id),
                                null, Map.of("employmentId", emp.id(), "componentCode", comp.componentCode(),
                                        "effectiveDate", request.effectiveDate().toString(), "amount", "***"),
                                request.spOverrideReason() != null ? request.spOverrideReason() : request.reason(),
                                ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(created), false);
                    }
            );
            return fromJson(result.responseBodyJson(), CompensationAssignmentRow.class);
        });
    }

    public List<CompensationAssignmentRow> listAssignments(HrisSessionPrincipal actor, Long employmentId, int page, int size) {
        requirePayrollReadAccess(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = Math.max(page, 0) * safeSize;
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), null, MODULE_CODE);
            return repository.listAssignments(actor.tenantId(), employmentId, safeSize, offset);
        });
    }

    public VariableImportPreviewResponse previewVariableImport(HrisSessionPrincipal actor, VariableImportBatchRequest request) {
        requirePayrollAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            List<String> errors = new ArrayList<>();
            int valid = 0;
            int idx = 0;
            for (VariableImportRow row : request.rows()) {
                idx++;
                var empOpt = employeeRepository.findEmploymentById(actor.tenantId(), row.employmentId());
                if (empOpt.isEmpty()) {
                    errors.add("Baris " + idx + ": employmentId " + row.employmentId() + " tidak ditemukan.");
                    continue;
                }
                if (row.amount().compareTo(BigDecimal.ZERO) < 0) {
                    errors.add("Baris " + idx + ": nominal tidak boleh negatif.");
                    continue;
                }
                if (repository.findComponentByCode(actor.tenantId(), empOpt.get().employerCompanyId(), row.componentCode().trim().toUpperCase()).isEmpty()) {
                    errors.add("Baris " + idx + ": componentCode " + row.componentCode() + " tidak ditemukan.");
                    continue;
                }
                valid++;
            }
            return new VariableImportPreviewResponse(request.rows().size(), valid, errors);
        });
    }

    public List<CompensationAssignmentRow> commitVariableImport(
            HrisSessionPrincipal actor,
            VariableImportBatchRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            VariableImportPreviewResponse preview = previewVariableImport(actor, request);
            if (!preview.errors().isEmpty()) {
                throw new ConflictException("IMPORT_VALIDATION_FAILED",
                        "Import dibatalkan (atomic): " + String.join("; ", preview.errors()));
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/compensation/imports/commit",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        List<CompensationAssignmentRow> createdRows = new ArrayList<>();
                        for (VariableImportRow row : request.rows()) {
                            EmploymentRow emp = employeeRepository.findEmploymentById(actor.tenantId(), row.employmentId()).orElseThrow();
                            PayrollComponentRow comp = repository.findComponentByCode(
                                    actor.tenantId(), emp.employerCompanyId(), row.componentCode().trim().toUpperCase()).orElseThrow();
                            long id = repository.insertAssignment(
                                    actor.tenantId(), emp.id(), comp.id(), row.amount(),
                                    row.effectiveDate(), row.effectiveDate(), "IMPORT",
                                    row.reason(), null, actor.userId());
                            createdRows.add(repository.findAssignmentById(actor.tenantId(), id).orElseThrow());
                        }
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), null, ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "COMPENSATION_IMPORT_COMMITTED",
                                "compensation_assignment", "BATCH",
                                null, Map.of("rowCount", createdRows.size()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(createdRows), false);
                    }
            );
            try {
                return List.of(objectMapper.readValue(result.responseBodyJson(), CompensationAssignmentRow[].class));
            } catch (Exception ex) {
                throw new IllegalStateException("Gagal deserialisasi hasil import.", ex);
            }
        });
    }

    public void deleteFutureAssignment(
            HrisSessionPrincipal actor,
            long assignmentId,
            String reason,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollAccess(actor);
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Alasan penghapusan wajib diisi.");
        }
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            CompensationAssignmentRow existing = repository.findAssignmentById(actor.tenantId(), assignmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Data kompensasi tidak ditemukan."));
            if (!existing.effectiveDate().isAfter(LocalDate.now(clock))) {
                throw new ConflictException("COMPENSATION_IMMUTABLE",
                        "Kompensasi yang sudah berlaku bersifat IMMUTABLE dan tidak dapat dihapus.");
            }
            idempotencyService.execute(
                    idempotencyKey,
                    "DELETE /api/v1/compensation/assignments/" + assignmentId,
                    assignmentId + ":" + reason,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.softDeleteFutureAssignment(actor.tenantId(), assignmentId, reason.trim(), actor.userId());
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), null, ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "COMPENSATION_SOFT_DELETED",
                                "compensation_assignment", String.valueOf(assignmentId),
                                Map.of("effectiveDate", existing.effectiveDate().toString()), Map.of("isDeleted", true),
                                reason.trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, "{}", false);
                    }
            );
            return null;
        });
    }

    private static void requirePayrollAccess(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> Set.of("PAYROLL_OFFICER", "SYSTEM_ADMIN").contains(r))) {
            throw new AccessDeniedException("Hanya Payroll Officer atau System Admin yang dapat mengubah data kompensasi.");
        }
    }

    private static void requirePayrollReadAccess(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> Set.of("PAYROLL_OFFICER", "SYSTEM_ADMIN", "AUDITOR").contains(r))) {
            throw new AccessDeniedException("Akses data kompensasi ditolak.");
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
