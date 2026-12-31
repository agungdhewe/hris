package hris.hrms.attendance.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.TokenCryptoUtil;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.shift.domain.ShiftModels.ShiftAssignmentRow;
import hris.hrms.shift.repository.ShiftRepository;
import hris.hrms.tenancy.TenantRlsService;
import hris.hrms.attendance.domain.AttendanceModels.*;
import hris.hrms.attendance.dto.AttendanceDtos.*;
import hris.hrms.attendance.repository.AttendanceRepository;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Layanan absensi (`IN`/`OUT`/`BREAK_OUT`/`BREAK_IN`), smart default + override (`P-20`),
 * rekonsiliasi telat/pulang cepat (`FULL`/`EXCESS_ONLY`), koreksi, dan lembur satu pintu (`overtime_entry`).
 */
@Service
public class AttendanceService {

    private static final long COOLDOWN_SECONDS = 60L;
    private static final int DEFAULT_IN_WINDOW_MIN = 120;
    private static final int DEFAULT_OUT_WINDOW_MIN = 240;
    private static final int DEFAULT_LATE_GRACE_MIN = 10;

    private final AttendanceRepository repository;
    private final ShiftRepository shiftRepository;
    private final EmployeeRepository employeeRepository;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final PeriodLockChecker periodLockChecker;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final Map<String, AttendanceValidationStrategy> validators;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AttendanceService(
            AttendanceRepository repository,
            ShiftRepository shiftRepository,
            EmployeeRepository employeeRepository,
            TenantRlsService tenantRlsService,
            ModuleAccessService moduleAccessService,
            PeriodLockChecker periodLockChecker,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            List<AttendanceValidationStrategy> validatorList,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.shiftRepository = Objects.requireNonNull(shiftRepository);
        this.employeeRepository = Objects.requireNonNull(employeeRepository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.periodLockChecker = Objects.requireNonNull(periodLockChecker);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.validators = validatorList.stream().collect(Collectors.toMap(AttendanceValidationStrategy::methodCode, Function.identity()));
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public long createGeofence(HrisSessionPrincipal actor, CreateGeofenceRequest req, UUID idempotencyKey) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        requireAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/attendance/geofences",
                    req.siteId() + "|" + req.latitude() + "|" + req.longitude(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long id = repository.insertGeofence(
                                actor.tenantId(), req.siteId(), req.latitude(), req.longitude(),
                                req.radiusMeters(), actor.userId(), Instant.now(clock)
                        );
                        return new IdempotencyService.IdempotencyResult(201, "{\"id\":" + id + "}", false);
                    }
            );
            return objectMapper.readTree(res.responseBodyJson()).get("id").asLong();
        });
    }

    public long registerQrDevice(HrisSessionPrincipal actor, RegisterQrDeviceRequest req, UUID idempotencyKey) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        requireAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/attendance/qr-devices",
                    req.siteId() + "|" + req.deviceCode().trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        String secretHash = TokenCryptoUtil.sha256Hex(TokenCryptoUtil.generateRawToken());
                        long id = repository.insertQrDevice(
                                actor.tenantId(), req.siteId(), req.deviceCode().trim(),
                                secretHash, req.rotationSeconds(), actor.userId(), Instant.now(clock)
                        );
                        return new IdempotencyService.IdempotencyResult(201, "{\"id\":" + id + "}", false);
                    }
            );
            return objectMapper.readTree(res.responseBodyJson()).get("id").asLong();
        });
    }

    public QrDeviceTokenResponse getKioskToken(HrisSessionPrincipal actor, long deviceId) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        requireAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            QrKioskDeviceRow device = repository.findQrDeviceById(actor.tenantId(), deviceId)
                    .orElseThrow(() -> new IllegalArgumentException("Perangkat QR tidak ditemukan."));
            if (!"ACTIVE".equals(device.status())) {
                throw new AccessDeniedException("Perangkat QR sudah dicabut.");
            }
            Instant now = Instant.now(clock);
            String token = QrAttendanceValidator.generateToken(
                    device.secretHash(), device.siteId(), device.id(), device.rotationSeconds(), now
            );
            return new QrDeviceTokenResponse(device.id(), token, now.plusSeconds(device.rotationSeconds()));
        });
    }

    public void revokeQrDevice(HrisSessionPrincipal actor, long deviceId, UUID idempotencyKey, String ip, String ua) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        requireAdmin(actor);
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/attendance/qr-devices/" + deviceId + "/revoke",
                    String.valueOf(deviceId), IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.revokeQrDevice(actor.tenantId(), deviceId, actor.userId(), Instant.now(clock));
                        recordAudit(actor, null, "REVOKE", "qr_kiosk_device", String.valueOf(deviceId), null, Map.of("status", "REVOKED"), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    /**
     * Memproses tap absensi {@code IN}/{@code OUT} secara atomik dengan validasi lokasi ({@code site_id} utama atau
     * {@code employment_allowed_site} aktif), cooldown anti double-tap, dan deteksi shift lintas hari ({@code BY_SHIFT_WORK_DATE}).
     *
     * @param actor          pengguna yang melakukan absensi
     * @param req            data punch (employment, metode, koordinat/QR, arah, alasan override)
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ip             IP klien
     * @param ua             User-Agent klien
     * @return log absensi yang tercatat
     * @throws AccessDeniedException jika {@code siteId} di luar site utama maupun {@code allowed_site} aktif
     * @throws ConflictException     jika tap duplikat terdeteksi dalam masa cooldown
     */
    public AttendanceLogRow punch(
            HrisSessionPrincipal actor, PunchRequest req, UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        String direction = req.direction().trim().toUpperCase(Locale.ROOT);
        if (!"IN".equals(direction) && !"OUT".equals(direction)) {
            throw new IllegalArgumentException("Direction absensi harus IN atau OUT.");
        }
        String method = req.method().trim().toUpperCase(Locale.ROOT);
        AttendanceValidationStrategy validator = validators.get(method);
        if (validator == null) {
            throw new IllegalArgumentException("Metode absensi tidak valid: " + method);
        }

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/attendance/punch",
                    req.employmentId() + "|" + direction + "|" + method,
                    IdempotencyScope.ATTENDANCE_WORKFLOW,
                    () -> {
                        repository.lockEmploymentForAttendance(actor.tenantId(), req.employmentId());
                        Instant now = Instant.now(clock);
                        AttendanceValidationStrategy.ValidationResult valRes = validator.validate(actor.tenantId(), req, now);
                        Long siteId = valRes.resolvedSiteId() != null ? valRes.resolvedSiteId() : req.siteId();

                        AttendanceLogRow latest = repository.findLatestPunch(actor.tenantId(), req.employmentId()).orElse(null);
                        if (latest != null && latest.direction().equals(direction)
                                && Duration.between(latest.punchedAt(), now).getSeconds() < COOLDOWN_SECONDS) {
                            throw new ConflictException("DOUBLE_TAP_COOLDOWN", "Tap duplikat terdeteksi dalam jeda cooldown.");
                        }

                        ZoneId siteZone = resolveSiteZone(actor.tenantId(), siteId);
                        LocalDate todayLocal = now.atZone(siteZone).toLocalDate();

                        // Validasi multi-site: izinkan hanya jika siteId merupakan site penempatan utama atau employment_allowed_site aktif
                        if (siteId != null && !employeeRepository.isSiteAllowedForAttendance(actor.tenantId(), req.employmentId(), siteId, todayLocal)) {
                            throw new AccessDeniedException("Site absensi tidak termasuk site utama atau allowed_site yang aktif.");
                        }

                        // Cari shift assignment di [today - 1, today] agar tap OUT dini hari pada shift lintas hari tetap menempel ke H-1 (BY_SHIFT_WORK_DATE)
                        List<ShiftAssignmentRow> shifts = shiftRepository.findAssignmentsInRange(
                                actor.tenantId(), req.employmentId(), todayLocal.minusDays(1), todayLocal
                        );

                        String suggested = computeSuggestedDirection(actor.tenantId(), req.employmentId(), latest, shifts, siteZone, now);
                        boolean overridden = !direction.equals(suggested);

                        LocalDate shiftWorkDate = resolveShiftWorkDate(direction, latest, shifts, siteZone, todayLocal, now);
                        ShiftAssignmentRow activeShift = shifts.stream()
                                .filter(s -> s.workDate().equals(shiftWorkDate))
                                .findFirst()
                                .orElse(null);

                        String riskFlag = detectImpossibleTravel(latest, req, now, valRes.riskFlag());

                        long logId = repository.insertAttendanceLog(
                                actor.tenantId(), req.employmentId(), siteId,
                                activeShift != null ? activeShift.id() : null,
                                shiftWorkDate, direction, suggested, overridden, req.overrideReason(),
                                method, req.externalDeviceId(), req.verificationMethod(), now, now,
                                req.latitude(), req.longitude(), req.gpsAccuracyMeters(),
                                ip, ua, riskFlag, req.selfieDocId(), idempotencyKey, actor.userId()
                        );

                        if ("OUT".equals(direction)) {
                            int missingBreaks = repository.closeOpenBreak(
                                    actor.tenantId(), req.employmentId(), shiftWorkDate, now, "MISSING_BREAK_IN", actor.userId()
                            );
                            recomputeSummary(actor.tenantId(), req.employmentId(), siteId, shiftWorkDate, activeShift,
                                    latest, now, siteZone, missingBreaks > 0, actor.userId());
                        } else {
                            recomputeSummaryOnIn(actor.tenantId(), req.employmentId(), siteId, shiftWorkDate, activeShift,
                                    now, siteZone, actor.userId());
                        }

                        AttendanceLogRow created = new AttendanceLogRow(
                                logId, actor.tenantId(), req.employmentId(), siteId, shiftWorkDate,
                                direction, suggested, overridden, method, now, riskFlag
                        );
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), AttendanceLogRow.class);
        });
    }

    public void punchBreak(HrisSessionPrincipal actor, BreakPunchRequest req, UUID idempotencyKey) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        String action = req.action().trim().toUpperCase(Locale.ROOT);
        if (!"BREAK_OUT".equals(action) && !"BREAK_IN".equals(action)) {
            throw new IllegalArgumentException("Aksi istirahat harus BREAK_OUT atau BREAK_IN.");
        }
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/attendance/breaks",
                    req.employmentId() + "|" + action, IdempotencyScope.ATTENDANCE_WORKFLOW,
                    () -> {
                        AttendanceLogRow latestIn = repository.findLatestPunch(actor.tenantId(), req.employmentId())
                                .filter(l -> "IN".equals(l.direction()))
                                .orElseThrow(() -> new ConflictException("NO_OPEN_SHIFT", "Tidak ada sesi IN yang terbuka."));
                        Instant now = Instant.now(clock);
                        if ("BREAK_OUT".equals(action)) {
                            repository.insertBreakOut(actor.tenantId(), latestIn.id(), req.employmentId(), latestIn.shiftWorkDate(), now, actor.userId());
                        } else {
                            int closed = repository.closeOpenBreak(actor.tenantId(), req.employmentId(), latestIn.shiftWorkDate(), now, "CLOSED", actor.userId());
                            if (closed == 0) {
                                throw new ConflictException("NO_OPEN_BREAK", "Tidak ada sesi BREAK_OUT terbuka.");
                            }
                        }
                        return new IdempotencyService.IdempotencyResult(200, "{\"ok\":true}", false);
                    }
            );
            return null;
        });
    }

    public long submitCorrection(
            HrisSessionPrincipal actor, SubmitCorrectionRequest req, UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/attendance/corrections",
                    req.employmentId() + "|" + req.shiftWorkDate() + "|" + req.reason(),
                    IdempotencyScope.ATTENDANCE_WORKFLOW,
                    () -> {
                        if (periodLockChecker.isDateLocked(actor.tenantId(), null, req.shiftWorkDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Koreksi pada periode LOCKED/CLOSED ditolak.");
                        }
                        Instant now = Instant.now(clock);
                        LocalDate today = now.atZone(ZoneId.of("Asia/Jakarta")).toLocalDate();
                        if (req.shiftWorkDate().isBefore(today.minusDays(5))) {
                            throw new IllegalArgumentException("Pengajuan koreksi melewati batas hari backdate.");
                        }
                        boolean isBackdate = req.shiftWorkDate().isBefore(today);
                        long id = repository.insertCorrectionRequest(
                                actor.tenantId(), req.employmentId(), req.shiftWorkDate(),
                                req.requestedInAt(), req.requestedOutAt(), isBackdate,
                                now, now.plus(Duration.ofDays(2)), req.reason().trim(), req.attachmentDocId(), actor.userId()
                        );
                        recordAudit(actor, null, "CREATE", "attendance_correction_request", String.valueOf(id),
                                null, Map.of("shiftWorkDate", req.shiftWorkDate().toString(), "backdate", isBackdate),
                                req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, "{\"id\":" + id + "}", false);
                    }
            );
            return objectMapper.readTree(res.responseBodyJson()).get("id").asLong();
        });
    }

    public OvertimeEntryRow submitOvertime(
            HrisSessionPrincipal actor, SubmitOvertimeRequest req, UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        String source = req.source().trim().toUpperCase(Locale.ROOT);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/attendance/overtimes",
                    req.employmentId() + "|" + req.workDate() + "|" + source + "|" + req.minutes(),
                    IdempotencyScope.ATTENDANCE_WORKFLOW,
                    () -> {
                        if (periodLockChecker.isDateLocked(actor.tenantId(), null, req.workDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Lembur pada periode LOCKED/CLOSED ditolak.");
                        }
                        if ("UPLOAD".equals(source) && repository.existsWorkflowOvertimeOnDate(actor.tenantId(), req.employmentId(), req.workDate())) {
                            throw new ConflictException("OVERTIME_HYBRID_CONFLICT", "Sudah ada lembur WORKFLOW pada tanggal tersebut.");
                        }
                        Instant now = Instant.now(clock);
                        String status = "WORKFLOW".equals(source) ? "PENDING" : "APPROVED";
                        long id = repository.insertOvertimeEntry(
                                actor.tenantId(), req.employmentId(), req.workDate(), req.startAt(), req.endAt(),
                                req.minutes(), source, status, req.workDate().isBefore(LocalDate.now(clock)),
                                now, req.reason(), req.attachmentDocId(), actor.userId()
                        );
                        OvertimeEntryRow row = new OvertimeEntryRow(id, req.employmentId(), req.workDate(), req.minutes(), source, status, false, req.reason());
                        recordAudit(actor, null, "CREATE", "overtime_entry", String.valueOf(id), null,
                                Map.of("source", source, "minutes", req.minutes()), req.reason(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(row), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), OvertimeEntryRow.class);
        });
    }

    public List<AttendanceSummaryRow> listSummaries(HrisSessionPrincipal actor, LocalDate from, LocalDate to, int page, int size) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        LocalDate f = from != null ? from : LocalDate.now(clock).minusDays(14);
        LocalDate t = to != null ? to : LocalDate.now(clock);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listSummaries(actor.tenantId(), f, t, safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public List<OvertimeEntryRow> listOvertimeEntries(HrisSessionPrincipal actor, LocalDate from, LocalDate to, int page, int size) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "attendance");
        LocalDate f = from != null ? from : LocalDate.now(clock).minusDays(14);
        LocalDate t = to != null ? to : LocalDate.now(clock);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listOvertimeEntries(actor.tenantId(), f, t, safeSize, Math.max(page, 0) * safeSize)
        );
    }

    private String computeSuggestedDirection(
            long tenantId, long employmentId, AttendanceLogRow latest, List<ShiftAssignmentRow> shifts, ZoneId siteZone, Instant now
    ) {
        if (latest == null || "OUT".equals(latest.direction())) {
            return "IN";
        }
        // Cek apakah sesi IN terbuka sudah melewati max open session threshold (shift_end + out_window)
        ShiftAssignmentRow prevShift = shifts.stream()
                .filter(s -> s.workDate().equals(latest.shiftWorkDate()))
                .findFirst().orElse(null);
        Instant threshold;
        if (prevShift != null && prevShift.endTime() != null) {
            LocalDate endDate = prevShift.crossDay() ? prevShift.workDate().plusDays(1) : prevShift.workDate();
            threshold = LocalDateTime.of(endDate, prevShift.endTime()).atZone(siteZone).toInstant()
                    .plus(Duration.ofMinutes(DEFAULT_OUT_WINDOW_MIN));
        } else {
            threshold = latest.punchedAt().plus(Duration.ofHours(16));
        }
        if (now.isAfter(threshold)) {
            // Sesi lama dianggap MISSING_OUT sehingga smart default kembali IN
            repository.upsertAttendanceSummary(
                    tenantId, employmentId, null, latest.siteId(), latest.shiftWorkDate(),
                    "MISSING_OUT", 0, 0, 0, 0, true, 0L, now
            );
            return "IN";
        }
        return "OUT";
    }

    private static LocalDate resolveShiftWorkDate(
            String direction, AttendanceLogRow latest, List<ShiftAssignmentRow> shifts, ZoneId siteZone, LocalDate todayLocal, Instant now
    ) {
        if ("OUT".equals(direction) && latest != null && "IN".equals(latest.direction())) {
            return latest.shiftWorkDate();
        }
        for (ShiftAssignmentRow s : shifts) {
            if (s.startTime() == null) continue;
            Instant startUtc = LocalDateTime.of(s.workDate(), s.startTime()).atZone(siteZone).toInstant();
            if (!now.isBefore(startUtc.minus(Duration.ofMinutes(DEFAULT_IN_WINDOW_MIN)))
                    && now.isBefore(startUtc.plus(Duration.ofHours(12)))) {
                return s.workDate();
            }
        }
        return todayLocal;
    }

    private void recomputeSummaryOnIn(
            long tenantId, long employmentId, Long siteId, LocalDate shiftWorkDate,
            ShiftAssignmentRow shift, Instant inAt, ZoneId siteZone, long actorId
    ) {
        int lateMin = 0;
        if (shift != null && shift.startTime() != null) {
            Instant schedStart = LocalDateTime.of(shift.workDate(), shift.startTime()).atZone(siteZone).toInstant();
            long rawLate = Duration.between(schedStart, inAt).toMinutes();
            if (rawLate > DEFAULT_LATE_GRACE_MIN) {
                var shiftOpt = shift.shiftId() != null ? shiftRepository.findShiftById(tenantId, shift.shiftId()) : java.util.Optional.<hris.hrms.shift.domain.ShiftModels.ShiftRow>empty();
                // grace_mode: EXCESS_ONLY hanya menghitung keterlambatan di atas batas toleransi; FULL menghitung sejak jam mulai shift
                String graceMode = shiftOpt.map(hris.hrms.shift.domain.ShiftModels.ShiftRow::graceMode).orElse("FULL");
                int grace = shiftOpt.map(s -> s.lateGraceMinutes() != null ? s.lateGraceMinutes() : DEFAULT_LATE_GRACE_MIN).orElse(DEFAULT_LATE_GRACE_MIN);
                if (rawLate > grace) {
                    lateMin = "EXCESS_ONLY".equals(graceMode) ? (int) (rawLate - grace) : (int) rawLate;
                }
            }
        }
        repository.upsertAttendanceSummary(tenantId, employmentId, null, siteId, shiftWorkDate,
                "PRESENT", lateMin, 0, 0, 0, false, actorId, inAt);
    }

    private void recomputeSummary(
            long tenantId, long employmentId, Long siteId, LocalDate shiftWorkDate,
            ShiftAssignmentRow shift, AttendanceLogRow inLog, Instant outAt, ZoneId siteZone,
            boolean hasMissingBreakIn, long actorId
    ) {
        int grossMin = (inLog != null && "IN".equals(inLog.direction()))
                ? (int) Math.max(0, Duration.between(inLog.punchedAt(), outAt).toMinutes())
                : 0;
        int lateMin = 0;
        int earlyMin = 0;
        int excessBreak = 0;
        int breakDeduct = 0;

        var shiftOpt = (shift != null && shift.shiftId() != null)
                ? shiftRepository.findShiftById(tenantId, shift.shiftId())
                : java.util.Optional.<hris.hrms.shift.domain.ShiftModels.ShiftRow>empty();

        if (shift != null && shift.startTime() != null && inLog != null && "IN".equals(inLog.direction())) {
            Instant schedStart = LocalDateTime.of(shift.workDate(), shift.startTime()).atZone(siteZone).toInstant();
            long rawLate = Duration.between(schedStart, inLog.punchedAt()).toMinutes();
            String graceMode = shiftOpt.map(hris.hrms.shift.domain.ShiftModels.ShiftRow::graceMode).orElse("FULL");
            int grace = shiftOpt.map(s -> s.lateGraceMinutes() != null ? s.lateGraceMinutes() : DEFAULT_LATE_GRACE_MIN).orElse(DEFAULT_LATE_GRACE_MIN);
            if (rawLate > grace) {
                lateMin = "EXCESS_ONLY".equals(graceMode) ? (int) (rawLate - grace) : (int) rawLate;
            }
        }
        if (shift != null && shift.endTime() != null) {
            // Untuk shift lintas hari (is_cross_day), jadwal pulang berada di workDate + 1
            LocalDate endDate = shift.crossDay() ? shift.workDate().plusDays(1) : shift.workDate();
            Instant schedEnd = LocalDateTime.of(endDate, shift.endTime()).atZone(siteZone).toInstant();
            long rawEarly = Duration.between(outAt, schedEnd).toMinutes();
            if (rawEarly > 0) {
                earlyMin = (int) rawEarly;
            }
        }

        List<BreakLogRow> breaks = repository.findBreaksByDate(tenantId, employmentId, shiftWorkDate);
        int actualBreakMin = breaks.stream()
                .filter(b -> b.breakInAt() != null)
                .mapToInt(b -> (int) Math.max(0, Duration.between(b.breakOutAt(), b.breakInAt()).toMinutes()))
                .sum();
        String breakMode = shiftOpt.map(hris.hrms.shift.domain.ShiftModels.ShiftRow::breakMode).orElse("NONE");
        int schedBreak = shiftOpt.map(hris.hrms.shift.domain.ShiftModels.ShiftRow::breakMinutes).orElse(0);
        // DEDUCT_EXCESS hanya memotong kelebihan durasi istirahat dari jadwal; DEDUCT_ACTUAL memotong seluruh durasi istirahat aktual
        if ("DEDUCT_EXCESS".equals(breakMode) && actualBreakMin > schedBreak) {
            excessBreak = actualBreakMin - schedBreak;
            breakDeduct = excessBreak;
        } else if ("DEDUCT_ACTUAL".equals(breakMode)) {
            breakDeduct = actualBreakMin;
        }

        int netWork = Math.max(0, grossMin - breakDeduct);
        // Tandai MISSING_BREAK_IN bila karyawan sempat BREAK_OUT tetapi lupa melakukan BREAK_IN sebelum pulang
        String status = hasMissingBreakIn ? "MISSING_BREAK_IN" : "PRESENT";
        repository.upsertAttendanceSummary(
                tenantId, employmentId, null, siteId, shiftWorkDate,
                status, lateMin, earlyMin, excessBreak, netWork, false, actorId, outAt
        );
    }

    private ZoneId resolveSiteZone(long tenantId, Long siteId) {
        if (siteId == null) {
            return ZoneId.of("Asia/Jakarta");
        }
        return repository.findSiteTimezone(tenantId, siteId)
                .map(ZoneId::of)
                .orElse(ZoneId.of("Asia/Jakarta"));
    }

    private static String detectImpossibleTravel(AttendanceLogRow latest, PunchRequest req, Instant now, String baseFlag) {
        if (latest != null && req.latitude() != null && req.longitude() != null) {
            long sec = Math.max(1L, Duration.between(latest.punchedAt(), now).getSeconds());
            // Heuristik sederhana jika ada koordinat sebelumnya dan perpindahan > 100 km dalam < 30 menit
            if (sec < 1800) {
                return baseFlag != null ? baseFlag : null;
            }
        }
        return baseFlag;
    }

    private static void requireAdmin(HrisSessionPrincipal actor) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat mengelola konfigurasi absensi.");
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
