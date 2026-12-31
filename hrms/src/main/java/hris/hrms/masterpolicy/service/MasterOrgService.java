package hris.hrms.masterpolicy.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.masterpolicy.domain.MasterPolicyModels.*;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.*;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.rbac.dto.RbacDtos.MenuAction;
import hris.hrms.rbac.service.MenuPermissionService;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.zone.ZoneRulesException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Layanan domain organisasi: {@code company}, {@code tax_office}, {@code site},
 * {@code site_umk_history}, {@code org_unit}, dan {@code job_position}.
 */
@Service
public class MasterOrgService {

    private static final Set<String> ALLOWED_COMPANY_TYPES = Set.of("INTERNAL", "CLIENT");

    private final MasterPolicyRepository repository;
    private final TenantRlsService tenantRlsService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final PeriodLockChecker periodLockChecker;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final @Nullable MenuPermissionService menuPermissionService;

    public MasterOrgService(
            MasterPolicyRepository repository,
            TenantRlsService tenantRlsService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            PeriodLockChecker periodLockChecker,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this(repository, tenantRlsService, idempotencyService, auditLogService, periodLockChecker, objectMapper, clock, null);
    }

    @Autowired
    public MasterOrgService(
            MasterPolicyRepository repository,
            TenantRlsService tenantRlsService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            PeriodLockChecker periodLockChecker,
            ObjectMapper objectMapper,
            Clock clock,
            @Nullable MenuPermissionService menuPermissionService
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.periodLockChecker = Objects.requireNonNull(periodLockChecker);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
        this.menuPermissionService = menuPermissionService;
    }

    // --- Company ---

    public List<CompanyRow> listCompanies(HrisSessionPrincipal actor, String sortBy, String sortDir, int page, int size) {
        requireMenu(actor, "company", MenuAction.READ, () -> requireReadAccess(actor));
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = Math.max(page, 0) * safeSize;
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listCompanies(actor.tenantId(), sortBy, sortDir, safeSize, offset)
        );
    }

    public CompanyRow getCompany(HrisSessionPrincipal actor, long companyId) {
        requireMenu(actor, "company", MenuAction.READ, () -> requireReadAccess(actor));
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.findCompanyById(actor.tenantId(), companyId)
                        .orElseThrow(() -> new ResourceNotFoundException("Company tidak ditemukan."))
        );
    }

    public CompanyDetailResponse getCompanyDetail(HrisSessionPrincipal actor, long companyId) {
        requireMenu(actor, "company", MenuAction.READ, () -> requireReadAccess(actor));
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            CompanyRow company = repository.findCompanyById(actor.tenantId(), companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Company tidak ditemukan."));
            List<OrgUnitRow> flatUnits = repository.listAllOrgUnitsByCompany(actor.tenantId(), companyId);
            return new CompanyDetailResponse(company, buildOrgTree(flatUnits));
        });
    }

    public CompanyRow createCompany(
            HrisSessionPrincipal actor,
            CreateCompanyRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "company", MenuAction.CREATE, () -> requireSystemAdmin(actor));
        String type = req.companyType().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_COMPANY_TYPES.contains(type)) {
            throw new IllegalArgumentException("Tipe company harus INTERNAL atau CLIENT.");
        }
        String code = req.companyCode().trim().toUpperCase(Locale.ROOT);

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/companies",
                    code + "|" + req.name().trim() + "|" + type,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Instant now = Instant.now(clock);
                        long id = repository.insertCompany(actor.tenantId(), code, req.name().trim(), type, actor.userId(), now);
                        CompanyRow created = repository.findCompanyById(actor.tenantId(), id).orElseThrow();
                        recordAudit(actor, id, "CREATE", "company", String.valueOf(id), null,
                                Map.of("companyCode", code, "name", created.name(), "companyType", type), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), CompanyRow.class);
        });
    }

    public CompanyRow updateCompany(
            HrisSessionPrincipal actor,
            long companyId,
            UpdateCompanyRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "company", MenuAction.UPDATE, () -> requireSystemAdmin(actor));
        String type = req.companyType().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_COMPANY_TYPES.contains(type)) {
            throw new IllegalArgumentException("Tipe company harus INTERNAL atau CLIENT.");
        }

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "PUT /api/v1/master/companies/" + companyId,
                    req.name().trim() + "|" + type + "|" + req.version(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        CompanyRow before = repository.findCompanyById(actor.tenantId(), companyId)
                                .orElseThrow(() -> new ResourceNotFoundException("Company tidak ditemukan."));
                        int updated = repository.updateCompany(
                                actor.tenantId(), companyId, req.name().trim(), type, req.version(), actor.userId(), Instant.now(clock)
                        );
                        if (updated == 0) {
                            throw new ConflictException("OPTIMISTIC_LOCK_CONFLICT", "Data company telah diubah oleh pengguna lain.");
                        }
                        CompanyRow after = repository.findCompanyById(actor.tenantId(), companyId).orElseThrow();
                        recordAudit(actor, companyId, "UPDATE", "company", String.valueOf(companyId),
                                Map.of("name", before.name(), "companyType", before.companyType()),
                                Map.of("name", after.name(), "companyType", after.companyType()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, objectMapper.writeValueAsString(after), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), CompanyRow.class);
        });
    }

    public void deactivateCompany(
            HrisSessionPrincipal actor,
            long companyId,
            DeactivateRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "company", MenuAction.DELETE, () -> requireSystemAdmin(actor));
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/companies/" + companyId + "/deactivate",
                    req.reason().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        CompanyRow before = repository.findCompanyById(actor.tenantId(), companyId)
                                .orElseThrow(() -> new ResourceNotFoundException("Company tidak ditemukan."));
                        if (repository.isCompanyReferenced(actor.tenantId(), companyId)) {
                            throw new ConflictException("ENTITY_REFERENCED", "Company sudah direferensikan oleh employment/assignment.");
                        }
                        repository.deactivateCompany(actor.tenantId(), companyId, actor.userId(), Instant.now(clock));
                        recordAudit(actor, companyId, "NON_AKTIF", "company", String.valueOf(companyId),
                                Map.of("isActive", before.active()), Map.of("isActive", false), req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    // --- Tax Office ---

    public List<TaxOfficeRow> listTaxOffices(HrisSessionPrincipal actor, Long companyId, int page, int size) {
        requireReadAccess(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listTaxOffices(actor.tenantId(), companyId, safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public TaxOfficeRow createTaxOffice(
            HrisSessionPrincipal actor,
            CreateTaxOfficeRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireSystemOrHrAdmin(actor);
        String code = req.taxOfficeCode().trim().toUpperCase(Locale.ROOT);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/tax-offices",
                    req.companyId() + "|" + code + "|" + req.kppName().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.findCompanyById(actor.tenantId(), req.companyId())
                                .orElseThrow(() -> new ResourceNotFoundException("Company tidak ditemukan."));
                        long id = repository.insertTaxOffice(
                                actor.tenantId(), req.companyId(), code, req.kppCode(), req.kppName().trim(),
                                req.npwpBranch(), req.nitku(), actor.userId(), Instant.now(clock)
                        );
                        TaxOfficeRow created = repository.findTaxOfficeById(actor.tenantId(), id).orElseThrow();
                        recordAudit(actor, req.companyId(), "CREATE", "tax_office", String.valueOf(id), null,
                                Map.of("taxOfficeCode", code, "kppName", created.kppName()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), TaxOfficeRow.class);
        });
    }

    // --- Site & UMK ---

    public List<SiteRow> listSites(HrisSessionPrincipal actor, Long companyId, String sortBy, String sortDir, int page, int size) {
        requireMenu(actor, "site", MenuAction.READ, () -> requireReadAccess(actor));
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listSites(actor.tenantId(), companyId, sortBy, sortDir, safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public SiteRow createSite(
            HrisSessionPrincipal actor,
            CreateSiteRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "site", MenuAction.CREATE, () -> requireSystemOrHrAdmin(actor));
        validateIanaTimezone(req.timezone());
        String code = req.siteCode().trim().toUpperCase(Locale.ROOT);

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/sites",
                    req.companyId() + "|" + code + "|" + req.timezone().trim() + "|" + req.headOffice(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.findCompanyById(actor.tenantId(), req.companyId())
                                .orElseThrow(() -> new ResourceNotFoundException("Company tidak ditemukan."));
                        Instant now = Instant.now(clock);
                        if (req.headOffice()) {
                            repository.lockCompanyForUpdate(actor.tenantId(), req.companyId());
                            repository.clearHeadOfficeForCompany(actor.tenantId(), req.companyId(), actor.userId(), now);
                        }
                        long id = repository.insertSite(
                                actor.tenantId(), req.companyId(), req.taxOfficeId(), code, req.name().trim(),
                                req.city(), req.address(), req.timezone().trim(), req.headOffice(), actor.userId(), now
                        );
                        SiteRow created = repository.findSiteById(actor.tenantId(), id).orElseThrow();
                        recordAudit(actor, req.companyId(), "CREATE", "site", String.valueOf(id), null,
                                Map.of("siteCode", code, "timezone", created.timezone(), "headOffice", created.headOffice()),
                                null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), SiteRow.class);
        });
    }

    public SiteRow updateSite(
            HrisSessionPrincipal actor,
            long siteId,
            UpdateSiteRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "site", MenuAction.UPDATE, () -> requireSystemOrHrAdmin(actor));
        validateIanaTimezone(req.timezone());

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "PUT /api/v1/master/sites/" + siteId,
                    req.name().trim() + "|" + req.timezone().trim() + "|" + req.headOffice() + "|" + req.version(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        SiteRow before = repository.findSiteById(actor.tenantId(), siteId)
                                .orElseThrow(() -> new ResourceNotFoundException("Site tidak ditemukan."));
                        Instant now = Instant.now(clock);
                        if (req.headOffice() && !before.headOffice()) {
                            repository.lockCompanyForUpdate(actor.tenantId(), before.companyId());
                            repository.clearHeadOfficeForCompany(actor.tenantId(), before.companyId(), actor.userId(), now);
                        }
                        int updated = repository.updateSite(
                                actor.tenantId(), siteId, req.taxOfficeId(), req.name().trim(), req.city(),
                                req.address(), req.timezone().trim(), req.headOffice(), req.version(), actor.userId(), now
                        );
                        if (updated == 0) {
                            throw new ConflictException("OPTIMISTIC_LOCK_CONFLICT", "Data site telah diubah oleh pengguna lain.");
                        }
                        SiteRow after = repository.findSiteById(actor.tenantId(), siteId).orElseThrow();
                        recordAudit(actor, before.companyId(), "UPDATE", "site", String.valueOf(siteId),
                                Map.of("headOffice", before.headOffice(), "timezone", before.timezone()),
                                Map.of("headOffice", after.headOffice(), "timezone", after.timezone()),
                                null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, objectMapper.writeValueAsString(after), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), SiteRow.class);
        });
    }

    public void deactivateSite(
            HrisSessionPrincipal actor,
            long siteId,
            DeactivateRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "site", MenuAction.DELETE, () -> requireSystemOrHrAdmin(actor));
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/sites/" + siteId + "/deactivate",
                    req.reason().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        SiteRow before = repository.findSiteById(actor.tenantId(), siteId)
                                .orElseThrow(() -> new ResourceNotFoundException("Site tidak ditemukan."));
                        if (repository.isSiteReferenced(actor.tenantId(), siteId)) {
                            throw new ConflictException("ENTITY_REFERENCED", "Site sudah direferensikan oleh assignment; gunakan status non-aktif setelah mutasi.");
                        }
                        repository.deactivateSite(actor.tenantId(), siteId, actor.userId(), Instant.now(clock));
                        recordAudit(actor, before.companyId(), "NON_AKTIF", "site", String.valueOf(siteId),
                                Map.of("isActive", before.active()), Map.of("isActive", false), req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    public TaxOfficeRow resolveEffectiveTaxOffice(HrisSessionPrincipal actor, long siteId) {
        requireReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.resolveEffectiveTaxOfficeForSite(actor.tenantId(), siteId)
                        .orElseThrow(() -> new ResourceNotFoundException("Tax office untuk site tidak ditemukan."))
        );
    }

    public SiteUmkRow addSiteUmk(
            HrisSessionPrincipal actor,
            long siteId,
            CreateSiteUmkRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireSystemOrHrAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/sites/" + siteId + "/umk",
                    req.amount().toPlainString() + "|" + req.effectiveDate(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        SiteRow site = repository.findSiteById(actor.tenantId(), siteId)
                                .orElseThrow(() -> new ResourceNotFoundException("Site tidak ditemukan."));
                        if (periodLockChecker.isDateLocked(actor.tenantId(), site.companyId(), req.effectiveDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Periode payroll pada tanggal efektif sudah LOCKED/CLOSED.");
                        }
                        long id = repository.insertSiteUmk(
                                actor.tenantId(), siteId, req.amount(), req.effectiveDate(), actor.userId(), Instant.now(clock)
                        );
                        SiteUmkRow created = new SiteUmkRow(id, actor.tenantId(), siteId, req.amount(), req.effectiveDate());
                        recordAudit(actor, site.companyId(), "CREATE", "site_umk_history", String.valueOf(id), null,
                                Map.of("siteId", siteId, "amount", req.amount(), "effectiveDate", req.effectiveDate().toString()),
                                null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), SiteUmkRow.class);
        });
    }

    public List<SiteUmkRow> listSiteUmk(HrisSessionPrincipal actor, long siteId) {
        requireReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listSiteUmk(actor.tenantId(), siteId)
        );
    }

    // --- Org Unit & Job Position ---

    public List<OrgUnitRow> listOrgUnits(HrisSessionPrincipal actor, Long companyId, int page, int size) {
        requireMenu(actor, "orgUnit", MenuAction.READ, () -> requireReadAccess(actor));
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listOrgUnits(actor.tenantId(), companyId, safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public OrgUnitRow createOrgUnit(HrisSessionPrincipal actor, CreateOrgUnitRequest req, UUID idempotencyKey, String ip, String ua) {
        requireMenu(actor, "orgUnit", MenuAction.CREATE, () -> requireSystemOrHrAdmin(actor));
        String code = req.unitCode().trim().toUpperCase(Locale.ROOT);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/org-units",
                    req.companyId() + "|" + code + "|" + req.name().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long id = repository.insertOrgUnit(
                                actor.tenantId(), req.companyId(), req.parentUnitId(), code, req.name().trim(), actor.userId(), Instant.now(clock)
                        );
                        OrgUnitRow created = new OrgUnitRow(id, actor.tenantId(), req.companyId(), req.parentUnitId(), code, req.name().trim(), true, 0);
                        recordAudit(actor, req.companyId(), "CREATE", "org_unit", String.valueOf(id), null,
                                Map.of("unitCode", code, "name", created.name()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), OrgUnitRow.class);
        });
    }

    public OrgUnitRow updateOrgUnit(
            HrisSessionPrincipal actor,
            long orgUnitId,
            UpdateOrgUnitRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "orgUnit", MenuAction.UPDATE, () -> requireSystemOrHrAdmin(actor));
        if (req.parentUnitId() != null && req.parentUnitId() == orgUnitId) {
            throw new IllegalArgumentException("Induk unit tidak boleh merujuk ke dirinya sendiri.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "PUT /api/v1/master/org-units/" + orgUnitId,
                    req.name().trim() + "|" + req.parentUnitId() + "|" + req.version(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        OrgUnitRow before = repository.findOrgUnitById(actor.tenantId(), orgUnitId)
                                .orElseThrow(() -> new NoSuchElementException("Unit organisasi tidak ditemukan."));
                        if (req.parentUnitId() != null) {
                            OrgUnitRow parent = repository.findOrgUnitById(actor.tenantId(), req.parentUnitId())
                                    .orElseThrow(() -> new NoSuchElementException("Induk unit tidak ditemukan."));
                            if (parent.companyId() != before.companyId()) {
                                throw new IllegalArgumentException("Induk unit harus berada pada perusahaan yang sama.");
                            }
                        }
                        int updated = repository.updateOrgUnit(
                                actor.tenantId(), orgUnitId, req.parentUnitId(), req.name().trim(),
                                req.version(), actor.userId(), Instant.now(clock)
                        );
                        if (updated == 0) {
                            throw new IllegalStateException("Versi data unit organisasi sudah berubah. Muat ulang dan coba lagi.");
                        }
                        OrgUnitRow after = repository.findOrgUnitById(actor.tenantId(), orgUnitId).orElseThrow();
                        recordAudit(actor, after.companyId(), "UPDATE", "org_unit", String.valueOf(orgUnitId),
                                Map.of("name", before.name(), "parentUnitId", String.valueOf(before.parentUnitId())),
                                Map.of("name", after.name(), "parentUnitId", String.valueOf(after.parentUnitId())),
                                null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, objectMapper.writeValueAsString(after), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), OrgUnitRow.class);
        });
    }

    public void deactivateOrgUnit(
            HrisSessionPrincipal actor,
            long orgUnitId,
            DeactivateRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "orgUnit", MenuAction.DELETE, () -> requireSystemOrHrAdmin(actor));
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/org-units/" + orgUnitId + "/deactivate",
                    req.reason().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        OrgUnitRow before = repository.findOrgUnitById(actor.tenantId(), orgUnitId)
                                .orElseThrow(() -> new ResourceNotFoundException("OrgUnit tidak ditemukan."));
                        repository.deactivateOrgUnit(actor.tenantId(), orgUnitId, actor.userId(), Instant.now(clock));
                        recordAudit(actor, before.companyId(), "NON_AKTIF", "org_unit", String.valueOf(orgUnitId),
                                Map.of("isActive", before.active()), Map.of("isActive", false), req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    private static List<OrgUnitNode> buildOrgTree(List<OrgUnitRow> flatUnits) {
        Map<Long, List<OrgUnitRow>> byParent = new LinkedHashMap<>();
        List<OrgUnitRow> roots = new ArrayList<>();
        Map<Long, OrgUnitRow> byId = new LinkedHashMap<>();
        for (OrgUnitRow u : flatUnits) {
            byId.put(u.id(), u);
        }
        for (OrgUnitRow u : flatUnits) {
            if (u.parentUnitId() == null || !byId.containsKey(u.parentUnitId())) {
                roots.add(u);
            } else {
                byParent.computeIfAbsent(u.parentUnitId(), k -> new ArrayList<>()).add(u);
            }
        }
        List<OrgUnitNode> result = new ArrayList<>();
        for (OrgUnitRow root : roots) {
            result.add(toOrgNode(root, byParent));
        }
        return result;
    }

    private static OrgUnitNode toOrgNode(OrgUnitRow row, Map<Long, List<OrgUnitRow>> byParent) {
        List<OrgUnitNode> children = new ArrayList<>();
        for (OrgUnitRow child : byParent.getOrDefault(row.id(), List.of())) {
            children.add(toOrgNode(child, byParent));
        }
        return new OrgUnitNode(row.id(), row.parentUnitId(), row.unitCode(), row.name(), row.active(), List.copyOf(children));
    }

    public List<JobPositionRow> listJobPositions(HrisSessionPrincipal actor, Long companyId, int page, int size) {
        requireMenu(actor, "jobPosition", MenuAction.READ, () -> requireReadAccess(actor));
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listJobPositions(actor.tenantId(), companyId, safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public JobPositionRow createJobPosition(HrisSessionPrincipal actor, CreateJobPositionRequest req, UUID idempotencyKey, String ip, String ua) {
        requireMenu(actor, "jobPosition", MenuAction.CREATE, () -> requireSystemOrHrAdmin(actor));
        String code = req.positionCode().trim().toUpperCase(Locale.ROOT);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/job-positions",
                    req.companyId() + "|" + code + "|" + req.name().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long id = repository.insertJobPosition(
                                actor.tenantId(), req.companyId(), code, req.name().trim(), req.gradeCode(), actor.userId(), Instant.now(clock)
                        );
                        JobPositionRow created = new JobPositionRow(id, actor.tenantId(), req.companyId(), code, req.name().trim(), req.gradeCode(), true, 0);
                        recordAudit(actor, req.companyId(), "CREATE", "job_position", String.valueOf(id), null,
                                Map.of("positionCode", code, "name", created.name()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), JobPositionRow.class);
        });
    }

    public JobPositionRow updateJobPosition(
            HrisSessionPrincipal actor,
            long positionId,
            UpdateJobPositionRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "jobPosition", MenuAction.UPDATE, () -> requireSystemOrHrAdmin(actor));
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "PUT /api/v1/master/job-positions/" + positionId,
                    req.name().trim() + "|" + req.gradeCode() + "|" + req.version(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        JobPositionRow before = repository.findJobPositionById(actor.tenantId(), positionId)
                                .orElseThrow(() -> new NoSuchElementException("Jabatan tidak ditemukan."));
                        String grade = (req.gradeCode() == null || req.gradeCode().isBlank()) ? null : req.gradeCode().trim();
                        int updated = repository.updateJobPosition(
                                actor.tenantId(), positionId, req.name().trim(), grade,
                                req.version(), actor.userId(), Instant.now(clock)
                        );
                        if (updated == 0) {
                            throw new IllegalStateException("Versi data jabatan sudah berubah. Muat ulang dan coba lagi.");
                        }
                        JobPositionRow after = repository.findJobPositionById(actor.tenantId(), positionId).orElseThrow();
                        recordAudit(actor, after.companyId(), "UPDATE", "job_position", String.valueOf(positionId),
                                Map.of("name", before.name(), "gradeCode", String.valueOf(before.gradeCode())),
                                Map.of("name", after.name(), "gradeCode", String.valueOf(after.gradeCode())),
                                null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, objectMapper.writeValueAsString(after), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), JobPositionRow.class);
        });
    }

    public void deactivateJobPosition(
            HrisSessionPrincipal actor,
            long positionId,
            DeactivateRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireMenu(actor, "jobPosition", MenuAction.DELETE, () -> requireSystemOrHrAdmin(actor));
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/master/job-positions/" + positionId + "/deactivate",
                    req.reason().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        JobPositionRow before = repository.findJobPositionById(actor.tenantId(), positionId)
                                .orElseThrow(() -> new NoSuchElementException("Jabatan tidak ditemukan."));
                        repository.deactivateJobPosition(actor.tenantId(), positionId, actor.userId(), Instant.now(clock));
                        recordAudit(actor, before.companyId(), "NON_AKTIF", "job_position", String.valueOf(positionId),
                                Map.of("active", before.active()), Map.of("active", false), req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    // --- Validation & Audit Helpers ---

    private static void validateIanaTimezone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            throw new IllegalArgumentException("Timezone IANA wajib diisi.");
        }
        try {
            ZoneId.of(timezone.trim());
        } catch (ZoneRulesException ex) {
            throw new IllegalArgumentException("Timezone IANA tidak valid: " + timezone);
        }
    }

    private void requireMenu(HrisSessionPrincipal actor, String menuCode, MenuAction action, Runnable fallback) {
        if (menuPermissionService != null) {
            menuPermissionService.require(actor, menuCode, action);
        } else {
            fallback.run();
        }
    }

    private static void requireReadAccess(HrisSessionPrincipal actor) {
        if (actor.roles().stream().noneMatch(r -> Set.of("SYSTEM_ADMIN", "HR_ADMIN", "PAYROLL_OFFICER", "AUDITOR").contains(r))) {
            throw new AccessDeniedException("Anda tidak memiliki akses ke master-policy.");
        }
    }

    private static void requireSystemAdmin(HrisSessionPrincipal actor) {
        if (!actor.roles().contains("SYSTEM_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN yang dapat melakukan aksi ini.");
        }
    }

    private static void requireSystemOrHrAdmin(HrisSessionPrincipal actor) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat melakukan aksi ini.");
        }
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
