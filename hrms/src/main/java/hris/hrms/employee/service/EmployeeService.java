package hris.hrms.employee.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.SessionRegistryService;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.employee.domain.EmployeeModels.*;
import hris.hrms.employee.dto.EmployeeDtos.*;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.security.crypto.FieldCryptoService;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Layanan manajemen karyawan 3 lapis ({@code person} -> {@code employment} -> {@code assignment}),
 * mendukung mode Payroll Only, Rehire, BENCH, masking/unmask PII, bulk export, dan scoping RBAC.
 */
@Service
public class EmployeeService {

    private static final Set<String> FULL_EMPLOYEE_READ_ROLES = Set.of("SYSTEM_ADMIN", "HR_ADMIN", "PAYROLL_OFFICER", "AUDITOR");

    private final EmployeeRepository repository;
    private final TenantRlsService tenantRlsService;
    private final FieldCryptoService fieldCryptoService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ModuleAccessService moduleAccessService;
    private final PeriodLockChecker periodLockChecker;
    private final SessionRegistryService sessionRegistryService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public EmployeeService(
            EmployeeRepository repository,
            TenantRlsService tenantRlsService,
            FieldCryptoService fieldCryptoService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            ModuleAccessService moduleAccessService,
            PeriodLockChecker periodLockChecker,
            SessionRegistryService sessionRegistryService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.fieldCryptoService = Objects.requireNonNull(fieldCryptoService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.periodLockChecker = Objects.requireNonNull(periodLockChecker);
        this.sessionRegistryService = Objects.requireNonNull(sessionRegistryService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public EmployeeDetailResponse createEmployee(
            HrisSessionPrincipal actor,
            CreateEmployeeRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireHrOrSysAdmin(actor);
        if (req.endDate() != null && req.endDate().isBefore(req.joinDate())) {
            throw new IllegalArgumentException("endDate tidak boleh lebih awal dari joinDate.");
        }

        boolean payrollOnly = !moduleAccessService.isModuleEnabled(actor.tenantId(), req.employerCompanyId(), "employee");
        if (payrollOnly && (req.accountNumber() == null || req.accountNumber().isBlank())) {
            throw new IllegalArgumentException("Mode Payroll Only mewajibkan rekening bank / metode bayar.");
        }

        String canonicalPayload = req.employerCompanyId() + "|" + req.employeeCode().trim() + "|"
                + FieldCryptoService.normalizePii(req.nik()) + "|" + req.rehire();

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees",
                    canonicalPayload,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        fieldCryptoService.acquireTenantBlindIndexLock(actor.tenantId(), "nik");
                        List<String> nikLookupHashes = fieldCryptoService.computeLookupBlindIndexes(
                                actor.tenantId(), "nik", req.nik()
                        );
                        PersonRow existingPerson = repository.findPersonByNikBlindIndexes(actor.tenantId(), nikLookupHashes)
                                .orElse(null);

                        if (existingPerson != null && !req.rehire()) {
                            throw new ConflictException("DUPLICATE_NIK", "NIK sudah terdaftar. Gunakan alur Rehire bila karyawan bergabung kembali.");
                        }

                        Instant now = Instant.now(clock);
                        long personId;
                        if (existingPerson != null) {
                            personId = existingPerson.id();
                            repository.updateUserAccountStatusByPerson(actor.tenantId(), personId, "ACTIVE", actor.userId(), now);
                        } else {
                            FieldCryptoService.EncryptedField nikEnc = fieldCryptoService.encrypt(req.nik().trim());
                            FieldCryptoService.BlindIndexResult nikBi = fieldCryptoService.computeBlindIndex(actor.tenantId(), "nik", req.nik());
                            FieldCryptoService.EncryptedField npwpEnc = fieldCryptoService.encrypt(req.npwp());
                            FieldCryptoService.BlindIndexResult npwpBi = fieldCryptoService.computeBlindIndex(actor.tenantId(), "npwp", req.npwp());

                            personId = repository.insertPerson(
                                    actor.tenantId(), req.fullName().trim(), req.birthDate(), req.gender(),
                                    req.personalEmail(), req.phone(), req.address(),
                                    nikEnc.value(), nikEnc.keyVersion(), nikBi.hash(), nikBi.keyVersion(),
                                    npwpEnc.value(), npwpEnc.keyVersion(), npwpBi.hash(), npwpBi.keyVersion(),
                                    req.noKk(), req.bpjsKesNo(), req.bpjsTkNo(), actor.userId(), now
                            );
                        }

                        String taxMethod = (req.taxMethod() != null && !req.taxMethod().isBlank())
                                ? req.taxMethod().trim().toUpperCase(Locale.ROOT)
                                : "GROSS";
                        long employmentId = repository.insertEmployment(
                                actor.tenantId(), personId, req.employerCompanyId(), req.employeeCode().trim(),
                                req.employmentType().trim().toUpperCase(Locale.ROOT), req.joinDate(), req.endDate(),
                                req.payGroupId(), req.taxCategory(), taxMethod, req.ptkpStatus(), actor.userId(), now
                        );

                        if (req.accountNumber() != null && !req.accountNumber().isBlank()) {
                            FieldCryptoService.EncryptedField accEnc = fieldCryptoService.encrypt(req.accountNumber().trim());
                            FieldCryptoService.BlindIndexResult accBi = fieldCryptoService.computeBlindIndex(
                                    actor.tenantId(), "account_number", req.accountNumber()
                            );
                            repository.insertBankAccount(
                                    actor.tenantId(), employmentId,
                                    req.bankCode() != null ? req.bankCode().trim() : "DEFAULT",
                                    req.accountHolderName() != null ? req.accountHolderName().trim() : req.fullName().trim(),
                                    accEnc.value(), accEnc.keyVersion(), accBi.hash(), accBi.keyVersion(),
                                    true, actor.userId(), now
                            );
                        }

                        if (!payrollOnly && (req.workCompanyId() != null || req.siteId() != null || req.unitId() != null || req.positionId() != null)) {
                            repository.insertAssignment(
                                    actor.tenantId(), employmentId,
                                    req.workCompanyId() != null ? req.workCompanyId() : req.employerCompanyId(),
                                    req.siteId(), req.unitId(), req.positionId(), req.managerUserAccountId(),
                                    "ACTIVE", req.joinDate(), null, actor.userId(), now
                            );
                        }

                        recordAudit(actor, req.employerCompanyId(), req.rehire() ? "REHIRE" : "CREATE",
                                "employment", String.valueOf(employmentId), null,
                                Map.of("employeeCode", req.employeeCode().trim(), "personId", personId),
                                null, ip, ua);

                        EmployeeDetailResponse detail = loadDetailInternal(actor.tenantId(), employmentId);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(detail), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), EmployeeDetailResponse.class);
        });
    }

    public List<EmployeeGridItem> listEmployees(
            HrisSessionPrincipal actor, Long employerCompanyId, String sortBy, String sortDir, int page, int size
    ) {
        requireFullReadAccess(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () ->
                repository.listEmployees(actor.tenantId(), employerCompanyId, sortBy, sortDir, safeSize, Math.max(page, 0) * safeSize)
                        .stream()
                        .map(row -> new EmployeeGridItem(
                                row.employmentId(),
                                row.personId(),
                                row.employerCompanyId(),
                                row.employeeCode(),
                                row.fullName(),
                                row.employmentStatus(),
                                FieldCryptoService.maskPii(fieldCryptoService.decrypt(row.nikValue(), row.nikKeyVersion())),
                                row.workCompanyId(),
                                row.siteId(),
                                row.hasUserAccount()
                        ))
                        .toList()
        );
    }

    public List<ClientSupervisorEmployeeItem> listForClientSupervisor(HrisSessionPrincipal actor, int page, int size) {
        if (!actor.roles().contains("CLIENT_SUPERVISOR")) {
            throw new AccessDeniedException("Endpoint ini khusus CLIENT_SUPERVISOR.");
        }
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            SupervisorScope scope = repository.findClientSupervisorScope(actor.tenantId(), actor.userId())
                    .orElseThrow(() -> new AccessDeniedException("Scope CLIENT_SUPERVISOR tidak ditemukan."));
            if (scope.workCompanyId() == null) {
                throw new AccessDeniedException("work_company_id supervisor belum dikonfigurasi.");
            }
            return repository.listForClientSupervisor(
                    actor.tenantId(), scope.workCompanyId(), scope.siteId(), safeSize, Math.max(page, 0) * safeSize
            );
        });
    }

    public EmployeeDetailResponse getEmployeeDetail(HrisSessionPrincipal actor, long employmentId) {
        if (actor.roles().contains("CLIENT_SUPERVISOR") && actor.roles().stream().noneMatch(FULL_EMPLOYEE_READ_ROLES::contains)) {
            throw new AccessDeniedException("CLIENT_SUPERVISOR tidak diizinkan membuka detail sensitif karyawan.");
        }
        requireFullReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> loadDetailInternal(actor.tenantId(), employmentId)
        );
    }

    public BankAccountMaskedDto addBankAccount(
            HrisSessionPrincipal actor, long employmentId, AddBankAccountRequest req,
            UUID idempotencyKey, String ip, String ua
    ) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")
                && !actor.roles().contains("PAYROLL_OFFICER")) {
            throw new AccessDeniedException("Anda tidak memiliki izin mengelola rekening bank.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees/" + employmentId + "/bank-accounts",
                    req.bankCode() + "|" + FieldCryptoService.normalizePii(req.accountNumber()),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        EmploymentRow emp = repository.findEmploymentById(actor.tenantId(), employmentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
                        if (req.effectiveDate() != null
                                && periodLockChecker.isDateLocked(actor.tenantId(), emp.employerCompanyId(), req.effectiveDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Tidak dapat mengubah rekening berlaku mundur pada periode LOCKED/PAID.");
                        }
                        FieldCryptoService.EncryptedField enc = fieldCryptoService.encrypt(req.accountNumber().trim());
                        FieldCryptoService.BlindIndexResult bi = fieldCryptoService.computeBlindIndex(
                                actor.tenantId(), "account_number", req.accountNumber()
                        );
                        long id = repository.insertBankAccount(
                                actor.tenantId(), employmentId, req.bankCode().trim(), req.accountHolderName().trim(),
                                enc.value(), enc.keyVersion(), bi.hash(), bi.keyVersion(), req.primary(), actor.userId(), Instant.now(clock)
                        );
                        recordAudit(actor, emp.employerCompanyId(), "CREATE", "employment_bank_account", String.valueOf(id),
                                null, Map.of("bankCode", req.bankCode().trim(), "accountNumber", req.accountNumber().trim()), null, ip, ua);
                        BankAccountMaskedDto dto = new BankAccountMaskedDto(
                                id, req.bankCode().trim(), req.accountHolderName().trim(),
                                FieldCryptoService.maskPii(req.accountNumber().trim()), req.primary(), true
                        );
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(dto), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), BankAccountMaskedDto.class);
        });
    }

    public void updateEmploymentTax(
            HrisSessionPrincipal actor, long employmentId, UpdateEmploymentTaxRequest req,
            UUID idempotencyKey, String ip, String ua
    ) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("PAYROLL_OFFICER")
                && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Anda tidak memiliki izin mengubah status pajak/pay_group.");
        }
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "PUT /api/v1/employees/" + employmentId + "/tax",
                    req.payGroupId() + "|" + req.ptkpStatus() + "|" + req.version(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        EmploymentRow before = repository.findEmploymentById(actor.tenantId(), employmentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
                        if (req.effectiveDate() != null
                                && periodLockChecker.isDateLocked(actor.tenantId(), before.employerCompanyId(), req.effectiveDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Perubahan efektif mundur ditolak pada periode LOCKED/PAID.");
                        }
                        int updated = repository.updateEmploymentTax(
                                actor.tenantId(), employmentId, req.payGroupId(), req.taxCategory(),
                                req.taxMethod().trim().toUpperCase(Locale.ROOT), req.ptkpStatus(),
                                req.version(), actor.userId(), Instant.now(clock)
                        );
                        if (updated == 0) {
                            throw new ConflictException("OPTIMISTIC_LOCK_CONFLICT", "Data employment telah diubah pengguna lain.");
                        }
                        recordAudit(actor, before.employerCompanyId(), "UPDATE", "employment", String.valueOf(employmentId),
                                Map.of("ptkpStatus", String.valueOf(before.ptkpStatus())),
                                Map.of("ptkpStatus", String.valueOf(req.ptkpStatus())), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, "{\"updated\":true}", false);
                    }
            );
            return null;
        });
    }

    public void createAssignment(
            HrisSessionPrincipal actor, long employmentId, CreateAssignmentRequest req,
            UUID idempotencyKey, String ip, String ua
    ) {
        requireHrOrSysAdmin(actor);
        if (req.validTo() != null && req.validTo().isBefore(req.validFrom())) {
            throw new IllegalArgumentException("validTo tidak boleh sebelum validFrom.");
        }
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees/" + employmentId + "/assignments",
                    req.workCompanyId() + "|" + req.siteId() + "|" + req.validFrom(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        EmploymentRow emp = repository.findEmploymentById(actor.tenantId(), employmentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
                        long id = repository.insertAssignment(
                                actor.tenantId(), employmentId, req.workCompanyId(), req.siteId(),
                                req.unitId(), req.positionId(), req.managerUserAccountId(),
                                "ACTIVE", req.validFrom(), req.validTo(), actor.userId(), Instant.now(clock)
                        );
                        recordAudit(actor, emp.employerCompanyId(), "CREATE", "assignment", String.valueOf(id),
                                null, Map.of("employmentId", employmentId, "validFrom", req.validFrom().toString()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, "{\"id\":" + id + "}", false);
                    }
            );
            return null;
        });
    }

    public void setBenchStatus(
            HrisSessionPrincipal actor, long employmentId, LocalDate effectiveDate,
            UUID idempotencyKey, String ip, String ua
    ) {
        requireHrOrSysAdmin(actor);
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees/" + employmentId + "/bench",
                    String.valueOf(effectiveDate),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        EmploymentRow emp = repository.findEmploymentById(actor.tenantId(), employmentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
                        Instant now = Instant.now(clock);
                        repository.endActiveAssignments(actor.tenantId(), employmentId, effectiveDate, actor.userId(), now);
                        repository.updateEmploymentStatus(actor.tenantId(), employmentId, "BENCH", null, actor.userId(), now);
                        recordAudit(actor, emp.employerCompanyId(), "UPDATE", "employment", String.valueOf(employmentId),
                                Map.of("status", emp.employmentStatus()), Map.of("status", "BENCH"), "Penempatan klien berakhir (BENCH)", ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, "{\"status\":\"BENCH\"}", false);
                    }
            );
            return null;
        });
    }

    public void terminateEmployment(
            HrisSessionPrincipal actor, long employmentId, TerminateEmploymentRequest req,
            UUID idempotencyKey, String ip, String ua
    ) {
        requireHrOrSysAdmin(actor);
        String targetStatus = req.status().trim().toUpperCase(Locale.ROOT);
        if (!"RESIGNED".equals(targetStatus) && !"TERMINATED".equals(targetStatus)) {
            throw new IllegalArgumentException("Status terminasi harus RESIGNED atau TERMINATED.");
        }
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees/" + employmentId + "/terminate",
                    targetStatus + "|" + req.endDate() + "|" + req.reason().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        EmploymentRow emp = repository.findEmploymentById(actor.tenantId(), employmentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
                        if (req.endDate().isBefore(emp.joinDate())) {
                            throw new IllegalArgumentException("endDate tidak boleh lebih awal dari joinDate.");
                        }
                        Instant now = Instant.now(clock);
                        repository.endActiveAssignments(actor.tenantId(), employmentId, req.endDate(), actor.userId(), now);
                        repository.updateEmploymentStatus(actor.tenantId(), employmentId, targetStatus, req.endDate(), actor.userId(), now);

                        int remainingActive = repository.countActiveEmploymentsForPerson(actor.tenantId(), emp.personId());
                        if (remainingActive == 0) {
                            repository.updateUserAccountStatusByPerson(actor.tenantId(), emp.personId(), "DISABLED", actor.userId(), now);
                            repository.findUserAccountIdByPersonId(actor.tenantId(), emp.personId())
                                    .ifPresent(uid -> sessionRegistryService.revokeAllUserSessions(actor.tenantId(), uid));
                        }

                        recordAudit(actor, emp.employerCompanyId(), "NON_AKTIF", "employment", String.valueOf(employmentId),
                                Map.of("status", emp.employmentStatus()), Map.of("status", targetStatus), req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, "{\"status\":\"" + targetStatus + "\"}", false);
                    }
            );
            return null;
        });
    }

    public UnmaskPiiResponse unmaskPii(
            HrisSessionPrincipal actor, long employmentId, String field, String ip, String ua
    ) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")
                && !actor.roles().contains("PAYROLL_OFFICER") && !actor.roles().contains("AUDITOR")) {
            throw new AccessDeniedException("Anda tidak memiliki izin unmask PII.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            EmploymentRow emp = repository.findEmploymentById(actor.tenantId(), employmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
            PersonRow person = repository.findPersonById(actor.tenantId(), emp.personId())
                    .orElseThrow(() -> new ResourceNotFoundException("Person tidak ditemukan."));

            String normField = field.trim().toLowerCase(Locale.ROOT);
            String plain = switch (normField) {
                case "nik" -> fieldCryptoService.decrypt(person.nikValue(), person.nikKeyVersion());
                case "npwp" -> fieldCryptoService.decrypt(person.npwpValue(), person.npwpKeyVersion());
                default -> throw new IllegalArgumentException("Field unmask tidak valid: " + field);
            };

            recordAudit(actor, emp.employerCompanyId(), "UNMASK_PII", "person", String.valueOf(person.id()),
                    null, Map.of("field", normField, "employmentId", employmentId), "Akses unmask PII", ip, ua);
            return new UnmaskPiiResponse(normField, plain);
        });
    }

    public String exportEmployeesCsv(HrisSessionPrincipal actor, Long employerCompanyId, String ip, String ua) {
        requireFullReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            List<EmployeeGridItem> items = repository.listEmployees(actor.tenantId(), employerCompanyId, "employeeCode", "ASC", 1000, 0)
                    .stream()
                    .map(row -> new EmployeeGridItem(
                            row.employmentId(), row.personId(), row.employerCompanyId(),
                            row.employeeCode(), row.fullName(), row.employmentStatus(),
                            FieldCryptoService.maskPii(fieldCryptoService.decrypt(row.nikValue(), row.nikKeyVersion())),
                            row.workCompanyId(), row.siteId(), row.hasUserAccount()
                    ))
                    .toList();

            recordAudit(actor, employerCompanyId, "BULK_EXPORT", "employment", "CSV",
                    null, Map.of("exportedRows", items.size()), "Export daftar karyawan CSV", ip, ua);

            StringBuilder csv = new StringBuilder("employee_code,full_name,status,nik_masked\n");
            for (EmployeeGridItem item : items) {
                csv.append(escapeCsv(item.employeeCode())).append(',')
                        .append(escapeCsv(item.fullName())).append(',')
                        .append(escapeCsv(item.employmentStatus())).append(',')
                        .append(escapeCsv(item.nikMasked())).append('\n');
            }
            return csv.toString();
        });
    }

    // --- Allowed Site & Allowed Company (V8) ---

    public List<AllowedSiteRow> listAllowedSites(HrisSessionPrincipal actor, long employmentId) {
        requireFullReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            repository.findEmploymentById(actor.tenantId(), employmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
            return repository.listAllowedSites(actor.tenantId(), employmentId);
        });
    }

    /**
     * Menambahkan relasi {@code employment_allowed_site} untuk mengizinkan absensi multi-site di luar site utama.
     *
     * @param actor          pengguna {@code HR_ADMIN} / {@code SYSTEM_ADMIN}
     * @param employmentId   ID employment karyawan
     * @param req            site target beserta rentang berlaku ({@code validFrom}..{@code validTo})
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ip             IP klien
     * @param ua             User-Agent klien
     * @return baris {@link AllowedSiteRow} yang tersimpan
     */
    public AllowedSiteRow addAllowedSite(
            HrisSessionPrincipal actor,
            long employmentId,
            UpsertAllowedSiteRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireHrOrSysAdmin(actor);
        if (req.validTo() != null && req.validTo().isBefore(req.validFrom())) {
            throw new IllegalArgumentException("validTo tidak boleh lebih kecil dari validFrom.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees/" + employmentId + "/allowed-sites",
                    req.siteId() + "|" + req.validFrom() + "|" + req.validTo(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        EmploymentRow emp = repository.findEmploymentById(actor.tenantId(), employmentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
                        repository.findActiveSiteCompanyId(actor.tenantId(), req.siteId())
                                .orElseThrow(() -> new ResourceNotFoundException("Site aktif tidak ditemukan pada tenant ini."));
                        long id = repository.insertAllowedSite(
                                actor.tenantId(), employmentId, req.siteId(), req.validFrom(), req.validTo(),
                                actor.userId(), Instant.now(clock)
                        );
                        AllowedSiteRow created = repository.findAllowedSiteById(actor.tenantId(), employmentId, id).orElseThrow();
                        recordAudit(actor, emp.employerCompanyId(), "CREATE", "employment_allowed_site", String.valueOf(id),
                                null, Map.of("employmentId", employmentId, "siteId", req.siteId(), "validFrom", req.validFrom().toString()),
                                null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), AllowedSiteRow.class);
        });
    }

    /**
     * Menonaktifkan relasi {@code employment_allowed_site} dengan kebijakan {@code NON_AKTIF} ({@code is_active = false}),
     * tanpa {@code HARD_DELETE} demi menjaga integritas jejak absensi dan audit.
     *
     * @param actor          pengguna {@code HR_ADMIN} / {@code SYSTEM_ADMIN}
     * @param employmentId   ID employment karyawan
     * @param allowedSiteId  ID relasi allowed site
     * @param req            alasan penonaktifan
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ip             IP klien
     * @param ua             User-Agent klien
     */
    public void deactivateAllowedSite(
            HrisSessionPrincipal actor,
            long employmentId,
            long allowedSiteId,
            DeactivateAllowedRelationRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireHrOrSysAdmin(actor);
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees/" + employmentId + "/allowed-sites/" + allowedSiteId + "/deactivate",
                    req.reason().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        EmploymentRow emp = repository.findEmploymentById(actor.tenantId(), employmentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
                        AllowedSiteRow before = repository.findAllowedSiteById(actor.tenantId(), employmentId, allowedSiteId)
                                .orElseThrow(() -> new ResourceNotFoundException("Allowed site tidak ditemukan."));
                        repository.deactivateAllowedSite(actor.tenantId(), employmentId, allowedSiteId, actor.userId(), Instant.now(clock));
                        recordAudit(actor, emp.employerCompanyId(), "NON_AKTIF", "employment_allowed_site", String.valueOf(allowedSiteId),
                                Map.of("isActive", before.active()), Map.of("isActive", false), req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    public List<AllowedCompanyRow> listAllowedCompanies(HrisSessionPrincipal actor, long employmentId) {
        requireFullReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            repository.findEmploymentById(actor.tenantId(), employmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
            return repository.listAllowedCompanies(actor.tenantId(), employmentId);
        });
    }

    /**
     * Menambahkan relasi {@code employment_allowed_company} agar karyawan dapat mengakses konteks multi-perusahaan.
     *
     * @param actor          pengguna {@code HR_ADMIN} / {@code SYSTEM_ADMIN}
     * @param employmentId   ID employment karyawan
     * @param req            company target beserta rentang berlaku ({@code validFrom}..{@code validTo})
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ip             IP klien
     * @param ua             User-Agent klien
     * @return baris {@link AllowedCompanyRow} yang tersimpan
     */
    public AllowedCompanyRow addAllowedCompany(
            HrisSessionPrincipal actor,
            long employmentId,
            UpsertAllowedCompanyRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireHrOrSysAdmin(actor);
        if (req.validTo() != null && req.validTo().isBefore(req.validFrom())) {
            throw new IllegalArgumentException("validTo tidak boleh lebih kecil dari validFrom.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees/" + employmentId + "/allowed-companies",
                    req.companyId() + "|" + req.validFrom() + "|" + req.validTo(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        EmploymentRow emp = repository.findEmploymentById(actor.tenantId(), employmentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
                        if (!repository.isActiveCompanyInTenant(actor.tenantId(), req.companyId())) {
                            throw new ResourceNotFoundException("Company aktif tidak ditemukan pada tenant ini.");
                        }
                        long id = repository.insertAllowedCompany(
                                actor.tenantId(), employmentId, req.companyId(), req.validFrom(), req.validTo(),
                                actor.userId(), Instant.now(clock)
                        );
                        AllowedCompanyRow created = repository.findAllowedCompanyById(actor.tenantId(), employmentId, id).orElseThrow();
                        recordAudit(actor, emp.employerCompanyId(), "CREATE", "employment_allowed_company", String.valueOf(id),
                                null, Map.of("employmentId", employmentId, "companyId", req.companyId(), "validFrom", req.validFrom().toString()),
                                null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), AllowedCompanyRow.class);
        });
    }

    /**
     * Menonaktifkan relasi {@code employment_allowed_company} dengan kebijakan {@code NON_AKTIF} ({@code is_active = false}),
     * tanpa {@code HARD_DELETE}.
     *
     * @param actor            pengguna {@code HR_ADMIN} / {@code SYSTEM_ADMIN}
     * @param employmentId     ID employment karyawan
     * @param allowedCompanyId ID relasi allowed company
     * @param req              alasan penonaktifan
     * @param idempotencyKey   kunci idempotensi mutasi
     * @param ip               IP klien
     * @param ua               User-Agent klien
     */
    public void deactivateAllowedCompany(
            HrisSessionPrincipal actor,
            long employmentId,
            long allowedCompanyId,
            DeactivateAllowedRelationRequest req,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        requireHrOrSysAdmin(actor);
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees/" + employmentId + "/allowed-companies/" + allowedCompanyId + "/deactivate",
                    req.reason().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        EmploymentRow emp = repository.findEmploymentById(actor.tenantId(), employmentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
                        AllowedCompanyRow before = repository.findAllowedCompanyById(actor.tenantId(), employmentId, allowedCompanyId)
                                .orElseThrow(() -> new ResourceNotFoundException("Allowed company tidak ditemukan."));
                        repository.deactivateAllowedCompany(actor.tenantId(), employmentId, allowedCompanyId, actor.userId(), Instant.now(clock));
                        recordAudit(actor, emp.employerCompanyId(), "NON_AKTIF", "employment_allowed_company", String.valueOf(allowedCompanyId),
                                Map.of("isActive", before.active()), Map.of("isActive", false), req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    private EmployeeDetailResponse loadDetailInternal(long tenantId, long employmentId) {
        EmploymentRow emp = repository.findEmploymentById(tenantId, employmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Employment tidak ditemukan."));
        PersonRow person = repository.findPersonById(tenantId, emp.personId())
                .orElseThrow(() -> new ResourceNotFoundException("Person tidak ditemukan."));
        AssignmentRow assign = repository.findActivePrimaryAssignment(tenantId, employmentId).orElse(null);
        Long userId = repository.findUserAccountIdByPersonId(tenantId, person.id()).orElse(null);
        List<BankAccountMaskedDto> banks = repository.listBankAccountsByEmployment(tenantId, employmentId).stream()
                .map(b -> new BankAccountMaskedDto(
                        b.id(),
                        b.bankCode(),
                        b.accountHolderName(),
                        FieldCryptoService.maskPii(fieldCryptoService.decrypt(b.accountNumberValue(), b.accountNumberKeyVersion())),
                        b.primary(),
                        b.active()
                ))
                .toList();

        return new EmployeeDetailResponse(
                emp.id(), person.id(), emp.employerCompanyId(), emp.employeeCode(), person.fullName(),
                person.personalEmail(), FieldCryptoService.maskPii(person.phone()),
                FieldCryptoService.maskPii(fieldCryptoService.decrypt(person.nikValue(), person.nikKeyVersion())),
                FieldCryptoService.maskPii(fieldCryptoService.decrypt(person.npwpValue(), person.npwpKeyVersion())),
                emp.employmentType(), emp.employmentStatus(), emp.joinDate(), emp.endDate(),
                emp.payGroupId(), emp.taxCategory(), emp.taxMethod(), emp.ptkpStatus(),
                assign != null ? assign.workCompanyId() : null,
                assign != null ? assign.siteId() : null,
                assign != null ? assign.unitId() : null,
                assign != null ? assign.positionId() : null,
                assign != null ? assign.managerUserAccountId() : null,
                userId != null, userId, banks
        );
    }

    private static void requireHrOrSysAdmin(HrisSessionPrincipal actor) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat melakukan mutasi karyawan.");
        }
    }

    private static void requireFullReadAccess(HrisSessionPrincipal actor) {
        if (actor.roles().stream().noneMatch(FULL_EMPLOYEE_READ_ROLES::contains)) {
            throw new AccessDeniedException("Anda tidak memiliki akses ke daftar karyawan lengkap.");
        }
    }

    private static String escapeCsv(String v) {
        if (v == null) return "";
        String escaped = v.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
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
