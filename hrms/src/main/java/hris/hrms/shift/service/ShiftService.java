package hris.hrms.shift.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.shift.domain.ShiftModels.*;
import hris.hrms.shift.dto.ShiftDtos.*;
import hris.hrms.shift.repository.ShiftRepository;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Layanan manajemen shift kerja, pola rotasi, dan penugasan jadwal anti-overlap (termasuk lintas hari).
 */
@Service
public class ShiftService {

    private static final Set<String> READ_ROLES = Set.of("SYSTEM_ADMIN", "HR_ADMIN", "CLIENT_SUPERVISOR", "PAYROLL_OFFICER", "AUDITOR", "EMPLOYEE");

    private final ShiftRepository repository;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final PeriodLockChecker periodLockChecker;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ShiftService(
            ShiftRepository repository,
            TenantRlsService tenantRlsService,
            ModuleAccessService moduleAccessService,
            PeriodLockChecker periodLockChecker,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.periodLockChecker = Objects.requireNonNull(periodLockChecker);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public ShiftRow createShift(
            HrisSessionPrincipal actor, CreateShiftRequest req, UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), req.companyId(), "shift");
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat mengelola master shift.");
        }

        boolean crossDay = !req.endTime().isAfter(req.startTime());
        long grossMinutes = computeShiftMinutes(req.startTime(), req.endTime(), crossDay);
        long netMinutes = grossMinutes - req.breakMinutes();
        if (netMinutes <= 0 || netMinutes > 1440) {
            throw new IllegalArgumentException("Durasi kerja bersih shift harus > 0 dan <= 24 jam.");
        }

        String code = req.shiftCode().trim().toUpperCase(Locale.ROOT);
        String breakMode = req.breakMode() != null ? req.breakMode().trim().toUpperCase(Locale.ROOT) : "NONE";
        String graceMode = req.graceMode() != null ? req.graceMode().trim().toUpperCase(Locale.ROOT) : "FULL";

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/shifts",
                    req.companyId() + "|" + code + "|" + req.startTime() + "|" + req.endTime(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Instant now = Instant.now(clock);
                        long id = repository.insertShift(
                                actor.tenantId(), req.companyId(), code, req.name().trim(),
                                req.startTime(), req.endTime(), crossDay, req.irregular(),
                                req.breakMinutes(), req.scheduledBreakStart(), req.scheduledBreakEnd(),
                                breakMode, graceMode, req.inWindowMinutes(), req.outWindowMinutes(),
                                req.lateGraceMinutes(), req.earlyLeaveGraceMinutes(), actor.userId(), now
                        );
                        ShiftRow created = repository.findShiftById(actor.tenantId(), id).orElseThrow();
                        recordAudit(actor, req.companyId(), "CREATE", "shift", String.valueOf(id), null,
                                Map.of("shiftCode", code, "isCrossDay", crossDay), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), ShiftRow.class);
        });
    }

    public List<ShiftRow> listShifts(HrisSessionPrincipal actor, int page, int size) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "shift");
        if (actor.roles().stream().noneMatch(READ_ROLES::contains)) {
            throw new AccessDeniedException("Anda tidak memiliki akses ke modul shift.");
        }
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listShifts(actor.tenantId(), safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public void deactivateShift(HrisSessionPrincipal actor, long shiftId, String reason, UUID idempotencyKey, String ip, String ua) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "shift");
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat menonaktifkan shift.");
        }
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/shifts/" + shiftId + "/deactivate",
                    reason.trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        ShiftRow shift = repository.findShiftById(actor.tenantId(), shiftId)
                                .orElseThrow(() -> new ResourceNotFoundException("Shift tidak ditemukan."));
                        if (repository.isShiftReferenced(actor.tenantId(), shiftId)) {
                            throw new ConflictException("SHIFT_IN_USE", "Shift sudah dipakai pada penugasan jadwal; gunakan non-aktif.");
                        }
                        repository.deactivateShift(actor.tenantId(), shiftId, actor.userId(), Instant.now(clock));
                        recordAudit(actor, shift.companyId(), "NON_AKTIF", "shift", String.valueOf(shiftId),
                                Map.of("isActive", true), Map.of("isActive", false), reason.trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    /**
     * Menjadwalkan shift harian karyawan dengan validasi scope ({@code CLIENT_SUPERVISOR} terbatas pada
     * {@code work_company_id} miliknya), lock periode payroll, dan anti-overlap jadwal lintas hari ({@code H-1 -> H}).
     *
     * @param actor          pengguna yang menugaskan shift
     * @param req            data penugasan shift (karyawan, tanggal kerja, shiftId / dayOff)
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ip             IP klien
     * @param ua             User-Agent klien
     * @return baris {@link ShiftAssignmentRow} yang tersimpan
     * @throws ConflictException jika periode sudah {@code LOCKED}/{@code CLOSED} atau terjadi bentrok jadwal
     */
    public ShiftAssignmentRow assignShift(
            HrisSessionPrincipal actor, CreateShiftAssignmentRequest req, UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "shift");
        validateAssignmentWritePermission(actor, req.employmentId());

        if (!req.dayOff() && req.shiftId() == null) {
            throw new IllegalArgumentException("shiftId wajib diisi bila bukan hari libur (is_day_off = false).");
        }
        String source = req.source() != null ? req.source().trim().toUpperCase(Locale.ROOT) : "MANUAL";

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/shifts/assignments",
                    req.employmentId() + "|" + req.workDate() + "|" + req.shiftId() + "|" + req.dayOff(),
                    IdempotencyScope.ATTENDANCE_WORKFLOW,
                    () -> {
                        if (periodLockChecker.isDateLocked(actor.tenantId(), null, req.workDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Jadwal pada periode LOCKED/CLOSED tidak dapat diubah.");
                        }
                        ShiftAssignmentRow created = assignShiftInternal(
                                actor.tenantId(), req.employmentId(), req.siteId(), req.workDate(),
                                req.shiftId(), req.dayOff(), source, actor.userId()
                        );
                        recordAudit(actor, null, "CREATE", "shift_assignment", String.valueOf(created.id()), null,
                                Map.of("employmentId", req.employmentId(), "workDate", req.workDate().toString(), "shiftId", String.valueOf(req.shiftId())),
                                null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), ShiftAssignmentRow.class);
        });
    }

    public List<ShiftAssignmentRow> listAssignments(HrisSessionPrincipal actor, LocalDate fromDate, LocalDate toDate, int page, int size) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "shift");
        if (actor.roles().stream().noneMatch(READ_ROLES::contains)) {
            throw new AccessDeniedException("Anda tidak memiliki akses ke jadwal shift.");
        }
        LocalDate from = fromDate != null ? fromDate : LocalDate.now(clock).minusDays(7);
        LocalDate to = toDate != null ? toDate : LocalDate.now(clock).plusDays(30);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listAssignments(actor.tenantId(), from, to, safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public ImportPreviewResponse previewCsvImport(HrisSessionPrincipal actor, String csvContent) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "shift");
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat import jadwal.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> parseAndValidateCsv(actor.tenantId(), csvContent));
    }

    public int commitCsvImport(HrisSessionPrincipal actor, String csvContent, UUID idempotencyKey, String ip, String ua) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "shift");
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat commit import jadwal.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/shifts/import/commit",
                    IdempotencyService.sha256Hex(csvContent),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        ImportPreviewResponse preview = parseAndValidateCsv(actor.tenantId(), csvContent);
                        if (preview.errorCount() > 0) {
                            throw new IllegalArgumentException("Import dibatalkan karena terdapat " + preview.errorCount() + " baris error.");
                        }
                        for (ImportPreviewRow row : preview.rows()) {
                            if (periodLockChecker.isDateLocked(actor.tenantId(), null, row.workDate())) {
                                throw new ConflictException("PERIOD_LOCKED", "Baris " + row.lineNumber() + " berada pada periode LOCKED.");
                            }
                            assignShiftInternal(
                                    actor.tenantId(), row.employmentId(), row.siteId(), row.workDate(),
                                    row.shiftId(), row.dayOff(), "IMPORT", actor.userId()
                            );
                        }
                        recordAudit(actor, null, "IMPORT", "shift_assignment", "CSV", null,
                                Map.of("importedRows", preview.totalRows()), "Import jadwal shift CSV", ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, "{\"imported\":" + preview.totalRows() + "}", false);
                    }
            );
            return objectMapper.readTree(res.responseBodyJson()).get("imported").asInt();
        });
    }

    private ShiftAssignmentRow assignShiftInternal(
            long tenantId, long employmentId, long siteId, LocalDate workDate,
            Long shiftId, boolean dayOff, String source, long actorId
    ) {
        repository.lockEmploymentForShift(tenantId, employmentId);

        ShiftRow targetShift = null;
        if (!dayOff && shiftId != null) {
            targetShift = repository.findShiftById(tenantId, shiftId)
                    .orElseThrow(() -> new ResourceNotFoundException("Shift tidak ditemukan."));
        }

        List<ShiftAssignmentRow> nearby = repository.findAssignmentsInRange(
                tenantId, employmentId, workDate.minusDays(1), workDate.plusDays(1)
        );
        if (targetShift != null) {
            LocalDateTime newStart = LocalDateTime.of(workDate, targetShift.startTime());
            LocalDateTime newEnd = LocalDateTime.of(
                    targetShift.crossDay() ? workDate.plusDays(1) : workDate,
                    targetShift.endTime()
            );
            for (ShiftAssignmentRow existing : nearby) {
                if (existing.dayOff() || existing.startTime() == null || existing.endTime() == null) {
                    if (existing.workDate().equals(workDate)) {
                        throw new ConflictException("SHIFT_OVERLAP", "Sudah ada jadwal di tanggal yang sama.");
                    }
                    continue;
                }
                LocalDateTime exStart = LocalDateTime.of(existing.workDate(), existing.startTime());
                LocalDateTime exEnd = LocalDateTime.of(
                        existing.crossDay() ? existing.workDate().plusDays(1) : existing.workDate(),
                        existing.endTime()
                );
                if (newStart.isBefore(exEnd) && exStart.isBefore(newEnd)) {
                    throw new ConflictException("SHIFT_OVERLAP", "Jadwal shift bertabrakan dengan jadwal pada " + existing.workDate());
                }
            }
        } else if (!nearby.stream().filter(a -> a.workDate().equals(workDate)).toList().isEmpty()) {
            throw new ConflictException("SHIFT_OVERLAP", "Sudah ada jadwal pada tanggal " + workDate);
        }

        long id = repository.insertShiftAssignment(
                tenantId, employmentId, siteId, workDate, shiftId, dayOff, source, actorId, Instant.now(clock)
        );
        return new ShiftAssignmentRow(
                id, tenantId, employmentId, siteId, workDate, shiftId, dayOff, source, 0,
                targetShift != null ? targetShift.startTime() : null,
                targetShift != null ? targetShift.endTime() : null,
                targetShift != null && targetShift.crossDay()
        );
    }

    private ImportPreviewResponse parseAndValidateCsv(long tenantId, String csvContent) {
        String[] lines = csvContent.split("\\r?\\n");
        List<ImportPreviewRow> rows = new ArrayList<>();
        int errors = 0;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || (i == 0 && line.toLowerCase(Locale.ROOT).startsWith("employee_code"))) {
                continue;
            }
            String[] cols = line.split(",");
            if (cols.length < 5) {
                errors++;
                rows.add(new ImportPreviewRow(i + 1, line, null, null, null, null, false, "Format kolom tidak lengkap"));
                continue;
            }
            String empCode = cols[0].trim();
            Long empId = repository.findEmploymentIdByCode(tenantId, empCode).orElse(null);
            if (empId == null) {
                errors++;
                rows.add(new ImportPreviewRow(i + 1, empCode, null, null, null, null, false, "employee_code tidak ditemukan: " + empCode));
                continue;
            }
            try {
                long siteId = Long.parseLong(cols[1].trim());
                LocalDate workDate = LocalDate.parse(cols[2].trim());
                String shiftCode = cols[3].trim();
                boolean dayOff = Boolean.parseBoolean(cols[4].trim());
                Long shiftId = null;
                if (!dayOff) {
                    shiftId = repository.findShiftByCode(tenantId, shiftCode)
                            .map(ShiftRow::id)
                            .orElse(null);
                    if (shiftId == null) {
                        errors++;
                        rows.add(new ImportPreviewRow(i + 1, empCode, empId, siteId, workDate, null, false, "shift_code tidak ditemukan: " + shiftCode));
                        continue;
                    }
                }
                rows.add(new ImportPreviewRow(i + 1, empCode, empId, siteId, workDate, shiftId, dayOff, null));
            } catch (Exception ex) {
                errors++;
                rows.add(new ImportPreviewRow(i + 1, empCode, empId, null, null, null, false, "Format data tidak valid"));
            }
        }
        return new ImportPreviewResponse(rows.size(), errors, rows);
    }

    private void validateAssignmentWritePermission(HrisSessionPrincipal actor, long employmentId) {
        if (actor.roles().contains("SYSTEM_ADMIN") || actor.roles().contains("HR_ADMIN")) {
            return;
        }
        if (actor.roles().contains("CLIENT_SUPERVISOR")) {
            boolean allowed = Boolean.TRUE.equals(tenantRlsService.executeInTenantTransaction(
                    actor.tenantId(),
                    () -> repository.isEmploymentAssignedToSupervisorScope(actor.tenantId(), employmentId, actor.userId())
            ));
            if (allowed) {
                return;
            }
        }
        throw new AccessDeniedException("Anda tidak memiliki izin mengubah jadwal karyawan ini.");
    }

    private static long computeShiftMinutes(LocalTime start, LocalTime end, boolean crossDay) {
        LocalDate base = LocalDate.of(2026, 1, 1);
        LocalDateTime s = LocalDateTime.of(base, start);
        LocalDateTime e = LocalDateTime.of(crossDay ? base.plusDays(1) : base, end);
        return Duration.between(s, e).toMinutes();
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
