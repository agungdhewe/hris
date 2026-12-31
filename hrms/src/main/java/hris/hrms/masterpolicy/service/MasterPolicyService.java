package hris.hrms.masterpolicy.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.masterpolicy.domain.MasterPolicyModels;
import hris.hrms.masterpolicy.domain.MasterPolicyModels.*;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.*;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Layanan konfigurasi kebijakan hierarkis, {@code module_toggle}, {@code holiday_calendar},
 * {@code pay_group}, {@code disciplinary_level_policy}, {@code exit_clearance_template}, dan {@code announcement}.
 */
@Service
public class MasterPolicyService {

    private static final Set<String> ALLOWED_FREQUENCIES = Set.of("MONTHLY", "BIWEEKLY", "WEEKLY");
    private static final Set<String> ALLOWED_SP_EFFECTS = Set.of("NONE", "WARN", "BLOCK");

    private final MasterPolicyRepository repository;
    private final ModuleAccessService moduleAccessService;
    private final TenantRlsService tenantRlsService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final PeriodLockChecker periodLockChecker;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public MasterPolicyService(
            MasterPolicyRepository repository,
            ModuleAccessService moduleAccessService,
            TenantRlsService tenantRlsService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            PeriodLockChecker periodLockChecker,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.periodLockChecker = Objects.requireNonNull(periodLockChecker);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public UiContextResponse getUiContext(HrisSessionPrincipal actor) {
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            int companyCount = repository.countActiveCompanies(actor.tenantId());
            int siteCount = repository.countActiveSites(actor.tenantId());
            Map<String, Boolean> modules = moduleAccessService.getEnabledModules(actor.tenantId(), null);
            return new UiContextResponse(
                    "HRIS Back-Office",
                    "0.1.0",
                    actor.tenantId(),
                    actor.tenantCode(),
                    new UiUserSummary(actor.username(), actor.username(), "", actor.roles(), false, false),
                    List.of(),
                    companyCount,
                    null,
                    siteCount,
                    companyCount > 1,
                    siteCount > 1,
                    modules,
                    actor.roles(),
                    Map.of()
            );
        });
    }

    // --- Module Toggle ---

    public List<ModuleToggleRow> listModuleToggles(HrisSessionPrincipal actor, Long companyId) {
        requireReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listModuleToggles(actor.tenantId(), companyId)
        );
    }

    public void upsertModuleToggle(
            HrisSessionPrincipal actor,
            UpsertModuleToggleRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        if (!actor.roles().contains("SYSTEM_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN yang dapat mengubah module_toggle.");
        }
        String moduleCode = req.moduleCode().trim().toLowerCase(Locale.ROOT);
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "PUT /api/v1/master/module-toggles",
                    req.companyId() + "|" + moduleCode + "|" + req.enabled(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.upsertModuleToggle(
                                actor.tenantId(), req.companyId(), moduleCode, req.enabled(), actor.userId(), Instant.now(clock)
                        );
                        recordAudit(actor, req.companyId(), "UPDATE", "module_toggle", moduleCode,
                                null, Map.of("moduleCode", moduleCode, "enabled", req.enabled()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, "{\"updated\":true}", false);
                    }
            );
            return null;
        });
    }

    // --- Holiday Calendar ---

    public List<HolidayRow> listHolidays(HrisSessionPrincipal actor, int page, int size) {
        requireReadAccess(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listActiveHolidays(actor.tenantId(), safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public HolidayRow createHoliday(
            HrisSessionPrincipal actor,
            CreateHolidayRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireSystemOrHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/holidays",
                    req.companyId() + "|" + req.siteId() + "|" + req.holidayDate() + "|" + req.name().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        if (periodLockChecker.isDateLocked(actor.tenantId(), req.companyId(), req.holidayDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Tidak dapat menambah hari libur pada periode LOCKED/CLOSED.");
                        }
                        long id = repository.insertHoliday(
                                actor.tenantId(), req.companyId(), req.siteId(), req.holidayDate(),
                                req.holidayType().trim().toUpperCase(Locale.ROOT), req.name().trim(), actor.userId(), Instant.now(clock)
                        );
                        HolidayRow created = repository.findActiveHolidayById(actor.tenantId(), id).orElseThrow();
                        recordAudit(actor, req.companyId(), "CREATE", "holiday_calendar", String.valueOf(id), null,
                                Map.of("holidayDate", req.holidayDate().toString(), "name", created.name()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), HolidayRow.class);
        });
    }

    public void softDeleteHoliday(
            HrisSessionPrincipal actor,
            long holidayId,
            DeactivateRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireSystemOrHrAdmin(actor);
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "DELETE /api/v1/master/holidays/" + holidayId,
                    req.reason().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        HolidayRow existing = repository.findActiveHolidayById(actor.tenantId(), holidayId)
                                .orElseThrow(() -> new ResourceNotFoundException("Hari libur tidak ditemukan."));
                        if (periodLockChecker.isDateLocked(actor.tenantId(), existing.companyId(), existing.holidayDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Tidak dapat menghapus hari libur pada periode LOCKED/CLOSED.");
                        }
                        repository.softDeleteHoliday(actor.tenantId(), holidayId, actor.userId(), req.reason().trim(), Instant.now(clock));
                        recordAudit(actor, existing.companyId(), "SOFT_DELETE", "holiday_calendar", String.valueOf(holidayId),
                                Map.of("holidayDate", existing.holidayDate().toString(), "name", existing.name()),
                                null, req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    // --- Pay Group ---

    public List<PayGroupRow> listPayGroups(HrisSessionPrincipal actor, String sortBy, String sortDir, int page, int size) {
        requireReadAccess(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listPayGroups(actor.tenantId(), sortBy, sortDir, safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public PayGroupRow createPayGroup(
            HrisSessionPrincipal actor,
            CreatePayGroupRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireSystemOrPayrollAdmin(actor);
        String freq = req.frequency().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_FREQUENCIES.contains(freq)) {
            throw new IllegalArgumentException("Frekuensi pay_group harus MONTHLY, BIWEEKLY, atau WEEKLY.");
        }
        String code = req.payGroupCode().trim().toUpperCase(Locale.ROOT);
        String rule = (req.holidayPayDateRule() != null && !req.holidayPayDateRule().isBlank())
                ? req.holidayPayDateRule().trim().toUpperCase(Locale.ROOT)
                : "PREVIOUS_WORKDAY";

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/pay-groups",
                    req.companyId() + "|" + code + "|" + freq,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long id = repository.insertPayGroup(
                                actor.tenantId(), req.companyId(), code, req.name().trim(), freq,
                                req.attendanceCutoffDay(), req.payDay(), rule, actor.userId(), Instant.now(clock)
                        );
                        PayGroupRow created = repository.findPayGroupById(actor.tenantId(), id).orElseThrow();
                        recordAudit(actor, req.companyId(), "CREATE", "pay_group", String.valueOf(id), null,
                                Map.of("payGroupCode", code, "payDay", created.payDay()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), PayGroupRow.class);
        });
    }

    public static LocalDate resolveEffectivePayDate(YearMonth month, int configuredPayDay) {
        int safeDay = Math.min(Math.max(configuredPayDay, 1), month.lengthOfMonth());
        return month.atDay(safeDay);
    }

    // --- Hierarchical Policy Setting ---

    public PolicySettingRow upsertPolicySetting(
            HrisSessionPrincipal actor,
            UpsertPolicySettingRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requirePolicyWritePermission(actor, req.policyKey());
        if (MasterPolicyModels.isForbiddenSecretKey(req.policyKey())) {
            throw new IllegalArgumentException("Key kebijakan terlarang untuk disimpan di database.");
        }
        for (String valKey : req.policyValue().keySet()) {
            if (MasterPolicyModels.isForbiddenSecretKey(valKey)) {
                throw new IllegalArgumentException("Payload mengandung key secret terlarang: " + valKey);
            }
        }
        validatePolicyBusinessRules(req.policyKey(), req.policyValue());

        String normalizedKey = req.policyKey().trim().toLowerCase(Locale.ROOT);
        String valueJson = objectMapper.writeValueAsString(req.policyValue());

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/policies",
                    normalizedKey + "|" + req.effectiveDate() + "|" + valueJson,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        if (periodLockChecker.isDateLocked(actor.tenantId(), req.companyId(), req.effectiveDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Tidak dapat mengubah kebijakan pada periode LOCKED/CLOSED.");
                        }
                        Instant now = Instant.now(clock);
                        long id = repository.insertPolicySetting(
                                actor.tenantId(), req.companyId(), req.siteId(), req.payGroupId(),
                                normalizedKey, valueJson, req.effectiveDate(), actor.userId(), now
                        );
                        PolicySettingRow created = repository.findPolicyById(actor.tenantId(), id).orElseThrow();
                        recordAudit(actor, req.companyId(), "CREATE", "policy_setting", String.valueOf(id), null,
                                Map.of("policyKey", normalizedKey, "effectiveDate", req.effectiveDate().toString()),
                                null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), PolicySettingRow.class);
        });
    }

    public PolicySettingRow updatePolicySettingWithVersion(
            HrisSessionPrincipal actor,
            long policyId,
            UpsertPolicySettingRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requirePolicyWritePermission(actor, req.policyKey());
        if (req.expectedVersion() == null) {
            throw new IllegalArgumentException("expectedVersion wajib diisi untuk update.");
        }
        String valueJson = objectMapper.writeValueAsString(req.policyValue());
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "PUT /api/v1/master/policies/" + policyId,
                    req.expectedVersion() + "|" + valueJson,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        PolicySettingRow before = repository.findPolicyById(actor.tenantId(), policyId)
                                .orElseThrow(() -> new ResourceNotFoundException("Kebijakan tidak ditemukan."));
                        if (periodLockChecker.isDateLocked(actor.tenantId(), before.companyId(), before.effectiveDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Kebijakan pada periode LOCKED/CLOSED tidak dapat diubah.");
                        }
                        int updated = repository.updatePolicySetting(
                                actor.tenantId(), policyId, valueJson, req.expectedVersion(), actor.userId(), Instant.now(clock)
                        );
                        if (updated == 0) {
                            throw new ConflictException("OPTIMISTIC_LOCK_CONFLICT", "Kebijakan telah diubah oleh pengguna lain.");
                        }
                        PolicySettingRow after = repository.findPolicyById(actor.tenantId(), policyId).orElseThrow();
                        recordAudit(actor, before.companyId(), "UPDATE", "policy_setting", String.valueOf(policyId),
                                Map.of("policyKey", before.policyKey()), Map.of("policyKey", after.policyKey()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, objectMapper.writeValueAsString(after), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), PolicySettingRow.class);
        });
    }

    public PolicySettingRow resolveEffectivePolicy(
            HrisSessionPrincipal actor,
            Long companyId,
            Long siteId,
            Long payGroupId,
            String policyKey,
            LocalDate asOfDate
    ) {
        requireReadAccess(actor);
        LocalDate effectiveAsOf = asOfDate != null ? asOfDate : LocalDate.now(clock);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.resolveEffectivePolicy(
                        actor.tenantId(), companyId, siteId, payGroupId,
                        policyKey.trim().toLowerCase(Locale.ROOT), effectiveAsOf
                ).orElseThrow(() -> new ResourceNotFoundException("Kebijakan '" + policyKey + "' belum dikonfigurasi."))
        );
    }

    // --- Disciplinary, Exit Clearance, Announcement ---

    public List<DisciplinaryLevelPolicyRow> listDisciplinaryPolicies(HrisSessionPrincipal actor) {
        requireReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listDisciplinaryPolicies(actor.tenantId())
        );
    }

    public DisciplinaryLevelPolicyRow upsertDisciplinaryPolicy(
            HrisSessionPrincipal actor,
            UpsertDisciplinaryLevelPolicyRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireSystemOrHrAdmin(actor);
        String promo = req.promotionEffect().trim().toUpperCase(Locale.ROOT);
        String salary = req.salaryEffect().trim().toUpperCase(Locale.ROOT);
        String mutation = req.mutationEffect().trim().toUpperCase(Locale.ROOT);
        String bonus = req.bonusEffect().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_SP_EFFECTS.containsAll(List.of(promo, salary, mutation, bonus))) {
            throw new IllegalArgumentException("Efek SP harus NONE, WARN, atau BLOCK.");
        }
        String levelCode = req.levelCode().trim().toUpperCase(Locale.ROOT);

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "PUT /api/v1/master/disciplinary-policies",
                    req.companyId() + "|" + levelCode + "|" + req.validityMonths(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long id = repository.upsertDisciplinaryLevelPolicy(
                                actor.tenantId(), req.companyId(), levelCode, req.levelName().trim(),
                                req.validityMonths(), promo, salary, mutation, bonus,
                                req.requireOverrideApproval(), actor.userId(), Instant.now(clock)
                        );
                        DisciplinaryLevelPolicyRow row = new DisciplinaryLevelPolicyRow(
                                id, actor.tenantId(), req.companyId(), levelCode, req.levelName().trim(),
                                req.validityMonths(), promo, salary, mutation, bonus, req.requireOverrideApproval(), true, 0
                        );
                        recordAudit(actor, req.companyId(), "UPSERT", "disciplinary_level_policy", String.valueOf(id),
                                null, Map.of("levelCode", levelCode, "validityMonths", req.validityMonths()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, objectMapper.writeValueAsString(row), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), DisciplinaryLevelPolicyRow.class);
        });
    }

    public List<ExitClearanceTemplateRow> listExitClearanceTemplates(HrisSessionPrincipal actor) {
        requireReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listExitClearanceTemplates(actor.tenantId())
        );
    }

    public ExitClearanceTemplateRow createExitClearanceTemplate(
            HrisSessionPrincipal actor,
            CreateExitClearanceTemplateRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireSystemOrHrAdmin(actor);
        String unitCode = req.unitCode().trim().toUpperCase(Locale.ROOT);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/exit-clearance-templates",
                    req.companyId() + "|" + unitCode + "|" + req.itemName().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long id = repository.insertExitClearanceTemplate(
                                actor.tenantId(), req.companyId(), unitCode, req.itemName().trim(),
                                req.ownerRole().trim().toUpperCase(Locale.ROOT), req.mandatory(),
                                actor.userId(), Instant.now(clock)
                        );
                        ExitClearanceTemplateRow row = new ExitClearanceTemplateRow(
                                id, actor.tenantId(), req.companyId(), unitCode, req.itemName().trim(),
                                req.ownerRole().trim().toUpperCase(Locale.ROOT), req.mandatory(), true, 0
                        );
                        recordAudit(actor, req.companyId(), "CREATE", "exit_clearance_template", String.valueOf(id),
                                null, Map.of("unitCode", unitCode, "itemName", row.itemName()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(row), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), ExitClearanceTemplateRow.class);
        });
    }

    public List<AnnouncementRow> listAnnouncements(HrisSessionPrincipal actor, int page, int size) {
        requireReadAccess(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listAnnouncements(actor.tenantId(), safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public AnnouncementRow createAnnouncement(
            HrisSessionPrincipal actor,
            CreateAnnouncementRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireSystemOrHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/announcements",
                    req.companyId() + "|" + req.title().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Instant now = Instant.now(clock);
                        Instant publishedAt = req.publishedAt() != null ? req.publishedAt() : now;
                        long id = repository.insertAnnouncement(
                                actor.tenantId(), req.companyId(), req.targetSiteId(), req.targetUnitId(),
                                req.title().trim(), req.body(), publishedAt, req.expiresAt(), actor.userId(), now
                        );
                        AnnouncementRow row = new AnnouncementRow(
                                id, actor.tenantId(), req.companyId(), req.targetSiteId(), req.targetUnitId(),
                                req.title().trim(), req.body(), publishedAt, req.expiresAt(), true, 0
                        );
                        recordAudit(actor, req.companyId(), "CREATE", "announcement", String.valueOf(id),
                                null, Map.of("title", row.title()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(row), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), AnnouncementRow.class);
        });
    }

    // --- Validation & RBAC Helpers ---

    private static void validatePolicyBusinessRules(String policyKey, Map<String, Object> value) {
        if ("sla_escalation".equalsIgnoreCase(policyKey)
                && Boolean.TRUE.equals(value.get("escalationEnabled"))) {
            Object recipients = value.get("escalationRecipients");
            if (!(recipients instanceof List<?> list) || list.isEmpty()) {
                throw new IllegalArgumentException("Eskalasi OVERDUE aktif wajib memiliki minimal 1 penerima.");
            }
        }
        for (String numericKey : List.of("in_window_minutes", "out_window_minutes", "late_grace_minutes",
                "early_leave_grace_minutes", "max_backdate_days", "max_delegation_days", "post_exit_readonly_days", "sla_value")) {
            Object v = value.get(numericKey);
            if (v instanceof Number num && num.doubleValue() < 0) {
                throw new IllegalArgumentException(numericKey + " tidak boleh negatif.");
            }
        }
    }

    private static void requireReadAccess(HrisSessionPrincipal actor) {
        if (actor.roles().stream().noneMatch(r -> Set.of("SYSTEM_ADMIN", "HR_ADMIN", "PAYROLL_OFFICER", "AUDITOR").contains(r))) {
            throw new AccessDeniedException("Anda tidak memiliki akses ke master-policy.");
        }
    }

    private static void requireSystemOrHrAdmin(HrisSessionPrincipal actor) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat melakukan aksi ini.");
        }
    }

    private static void requireSystemOrPayrollAdmin(HrisSessionPrincipal actor) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("PAYROLL_OFFICER")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau PAYROLL_OFFICER yang dapat mengelola pay_group.");
        }
    }

    private static void requirePolicyWritePermission(HrisSessionPrincipal actor, String policyKey) {
        if (actor.roles().contains("SYSTEM_ADMIN")) {
            return;
        }
        if (actor.roles().contains("HR_ADMIN") || actor.roles().contains("PAYROLL_OFFICER")) {
            return;
        }
        throw new AccessDeniedException("Anda tidak memiliki izin mengubah kebijakan " + policyKey);
    }

    private void recordAudit(
            HrisSessionPrincipal actor, Long companyId, String action, String entityType, String entityId,
            Map<String, ?> before, Map<String, ?> after, String reason, String ip, String ua
    ) {
        String cid = MDC.get(CorrelationIdFilter.MDC_KEY);
        auditLogService.record(new AuditEventRequest(
                actor.tenantId(), companyId, AuditEventRequest.ActorType.USER, actor.userId(),
                String.join(",", actor.roles()), null, action, entityType, entityId,
                before, after, reason, ip, ua, (cid != null && !cid.isBlank()) ? cid : UUID.randomUUID().toString()
        ));
    }
}
