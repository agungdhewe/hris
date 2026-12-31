package hris.hrms.leave.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.leave.domain.LeaveModels.*;
import hris.hrms.leave.domain.LeaveStateMachine;
import hris.hrms.leave.dto.LeaveDtos.*;
import hris.hrms.leave.repository.LeaveRepository;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.notification.NotificationOutboxService;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Layanan cuti, izin (telat/pulang cepat/½ hari), saldo ({@code SELECT ... FOR UPDATE}),
 * matriks kompatibilitas P-04, delegasi non-transitif, dan state machine approval.
 */
@Service
public class LeaveService {

    private final LeaveRepository repository;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final PeriodLockChecker periodLockChecker;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final NotificationOutboxService outboxService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public LeaveService(
            LeaveRepository repository,
            TenantRlsService tenantRlsService,
            ModuleAccessService moduleAccessService,
            PeriodLockChecker periodLockChecker,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            NotificationOutboxService outboxService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.periodLockChecker = Objects.requireNonNull(periodLockChecker);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.outboxService = Objects.requireNonNull(outboxService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public LeaveTypeRow createLeaveType(
            HrisSessionPrincipal actor, CreateLeaveTypeRequest req, UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), req.companyId(), "leave");
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat mengelola jenis cuti.");
        }
        String code = req.code().trim().toUpperCase(Locale.ROOT);
        String behavior = req.behaviorCategory().trim().toUpperCase(Locale.ROOT);
        String accrual = req.accrualMethod() != null ? req.accrualMethod().trim().toUpperCase(Locale.ROOT) : "LUMP_SUM";
        String basis = req.dayCountBasis() != null ? req.dayCountBasis().trim().toUpperCase(Locale.ROOT) : "BY_SHIFT_SCHEDULE";
        BigDecimal carryMax = req.carryForwardMax() != null ? req.carryForwardMax() : BigDecimal.ZERO;
        BigDecimal maxNeg = req.maxNegativeDays() != null ? req.maxNegativeDays() : BigDecimal.ZERO;

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/leaves/types", code + "|" + behavior,
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long id = repository.insertLeaveType(
                                actor.tenantId(), req.companyId(), code, req.name().trim(), behavior, accrual,
                                req.defaultQuota(), carryMax, req.expireMonth(), req.allowHalfDay(), basis,
                                req.allowNegativeBalance(), maxNeg, req.requireAdvanceExtraApproval(),
                                req.requireAttachment(), req.requireAttachmentAfterDays(), req.maxDaysPerRequest(),
                                req.approvalLevels(), actor.userId(), Instant.now(clock)
                        );
                        LeaveTypeRow created = repository.findLeaveTypeById(actor.tenantId(), id).orElseThrow();
                        recordAudit(actor, req.companyId(), "CREATE", "leave_type", String.valueOf(id),
                                null, Map.of("code", code, "behavior", behavior), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), LeaveTypeRow.class);
        });
    }

    public List<LeaveTypeRow> listLeaveTypes(HrisSessionPrincipal actor) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "leave");
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listLeaveTypes(actor.tenantId())
        );
    }

    public LeaveBalanceRow grantOrAccrueBalance(
            HrisSessionPrincipal actor, GrantLeaveBalanceRequest req, UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "leave");
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat mengubah saldo cuti.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/leaves/balances/grant",
                    req.employmentId() + "|" + req.leaveTypeId() + "|" + req.periodYear() + "|" + req.amount(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Instant now = Instant.now(clock);
                        LeaveTypeRow lt = repository.findLeaveTypeById(actor.tenantId(), req.leaveTypeId())
                                .orElseThrow(() -> new ResourceNotFoundException("Jenis cuti tidak ditemukan."));
                        BigDecimal minAllowed = lt.allowNegativeBalance()
                                ? lt.maxNegativeDays().negate()
                                : BigDecimal.ZERO;
                        LeaveBalanceRow bal = repository.lockAndFindBalance(
                                actor.tenantId(), req.employmentId(), req.leaveTypeId(), req.periodYear()
                        ).orElse(null);

                        long balId;
                        if (bal == null) {
                            balId = repository.insertBalance(
                                    actor.tenantId(), req.employmentId(), req.leaveTypeId(), req.periodYear(),
                                    req.amount(), minAllowed, actor.userId(), now
                            );
                        } else {
                            balId = bal.id();
                            repository.updateBalance(
                                    actor.tenantId(), balId, bal.entitled().add(req.amount()),
                                    bal.used(), bal.reserved(), actor.userId(), now
                            );
                        }
                        repository.insertLedger(
                                actor.tenantId(), balId, "ACCRUAL", req.amount(),
                                "leave_balance", balId, req.reason().trim(), actor.userId(), now
                        );
                        LeaveBalanceRow updated = repository.lockAndFindBalance(
                                actor.tenantId(), req.employmentId(), req.leaveTypeId(), req.periodYear()
                        ).orElseThrow();
                        recordAudit(actor, null, "ADJUSTMENT", "leave_balance", String.valueOf(balId),
                                null, Map.of("amount", req.amount()), req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, objectMapper.writeValueAsString(updated), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), LeaveBalanceRow.class);
        });
    }

    /**
     * Mengajukan permohonan cuti/izin dengan penguncian baris karyawan, validasi matriks kompatibilitas ({@code P-04}),
     * deteksi {@code BACKDATE}, dan reservasi saldo ({@code SELECT ... FOR UPDATE}) termasuk dukungan {@code ADVANCE_LEAVE}.
     *
     * @param actor          pengguna yang mengajukan cuti
     * @param req            data pengajuan cuti dan daftar approver berurutan (1–3 level)
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ip             IP klien
     * @param ua             User-Agent klien
     * @return data {@link LeaveRequestRow} yang terbentuk
     * @throws ConflictException jika periode terkunci, bentrok jadwal matriks {@code P-04}, atau saldo tidak mencukupi
     */
    public LeaveRequestRow submitLeaveRequest(
            HrisSessionPrincipal actor, SubmitLeaveRequest req, UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "leave");
        if (req.endDate().isBefore(req.startDate())) {
            throw new IllegalArgumentException("endDate tidak boleh lebih awal dari startDate.");
        }
        String kind = req.requestKind().trim().toUpperCase(Locale.ROOT);
        if (req.approverUserIds().isEmpty()) {
            throw new IllegalArgumentException("Minimal 1 approver wajib ditentukan.");
        }
        for (Long approverId : req.approverUserIds()) {
            if (approverId.equals(actor.userId())) {
                throw new IllegalArgumentException("Self-approval tidak diizinkan.");
            }
        }

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/leaves",
                    req.employmentId() + "|" + req.leaveTypeId() + "|" + kind + "|" + req.startDate() + "|" + req.endDate(),
                    IdempotencyScope.ATTENDANCE_WORKFLOW,
                    () -> {
                        // Kunci baris employment & cek lock periode sebelum reservasi saldo (anti-race condition)
                        repository.lockEmploymentForLeave(actor.tenantId(), req.employmentId());
                        if (periodLockChecker.isDateLocked(actor.tenantId(), null, req.startDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Pengajuan pada periode LOCKED/CLOSED ditolak.");
                        }

                        LeaveTypeRow lt = repository.findLeaveTypeById(actor.tenantId(), req.leaveTypeId())
                                .orElseThrow(() -> new ResourceNotFoundException("Jenis cuti tidak ditemukan."));

                        // Validasi matriks kompatibilitas P-04 terhadap pengajuan aktif di rentang tanggal yang sama
                        List<LeaveRequestRow> overlapping = repository.findOverlappingActiveRequests(
                                actor.tenantId(), req.employmentId(), req.startDate(), req.endDate()
                        );
                        validateOverlapMatrix(kind, overlapping);

                        Instant now = Instant.now(clock);
                        LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
                        // Pengajuan mundur (BACKDATE) ditandai untuk perhatian khusus approver
                        boolean isBackdate = req.startDate().isBefore(today);

                        boolean isAdvance = false;
                        if ("QUOTA_PAID".equals(lt.behaviorCategory())) {
                            int year = req.startDate().getYear();
                            LeaveBalanceRow bal = repository.lockAndFindBalance(
                                    actor.tenantId(), req.employmentId(), lt.id(), year
                            ).orElseThrow(() -> new IllegalArgumentException("Saldo cuti belum tersedia."));

                            BigDecimal projected = bal.available().subtract(req.totalDays());
                            BigDecimal minAllowed = lt.allowNegativeBalance()
                                    ? lt.maxNegativeDays().negate()
                                    : BigDecimal.ZERO;
                            if (projected.compareTo(minAllowed) < 0) {
                                throw new IllegalArgumentException("Saldo cuti tidak mencukupi (tersedia: " + bal.available() + ").");
                            }
                            isAdvance = projected.compareTo(BigDecimal.ZERO) < 0;
                            repository.updateBalance(
                                    actor.tenantId(), bal.id(), bal.entitled(),
                                    bal.used(), bal.reserved().add(req.totalDays()), actor.userId(), now
                            );
                            repository.insertLedger(
                                    actor.tenantId(), bal.id(), "RESERVE", req.totalDays().negate(),
                                    "leave_request", null, "Reserve saat submit cuti", actor.userId(), now
                            );
                        }

                        Instant slaDueAt = now.plus(Duration.ofDays(2));
                        long reqId = repository.insertLeaveRequest(
                                actor.tenantId(), req.employmentId(), lt.id(), kind,
                                req.startDate(), req.endDate(), req.startTime(), req.endTime(),
                                req.totalDays(), "PENDING", isBackdate, isAdvance,
                                now, slaDueAt, req.reason(), req.attachmentDocId(), actor.userId(), now
                        );

                        int levels = Math.min(lt.approvalLevels(), req.approverUserIds().size());
                        for (int i = 0; i < levels; i++) {
                            repository.insertApprovalStep(
                                    actor.tenantId(), "LEAVE_REQUEST", reqId, i + 1,
                                    req.approverUserIds().get(i), actor.userId(), now
                            );
                        }

                        LeaveRequestRow created = repository.findRequestById(actor.tenantId(), reqId).orElseThrow();
                        recordAudit(actor, null, "CREATE", "leave_request", String.valueOf(reqId), null,
                                Map.of("kind", kind, "totalDays", req.totalDays(), "advance", isAdvance, "backdate", isBackdate),
                                req.reason(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(created), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), LeaveRequestRow.class);
        });
    }

    /**
     * Memproses aksi approval ({@code APPROVE}, {@code REQUEST_REVISION}, {@code REJECT}) oleh approver asli,
     * penerima delegasi aktif (non-transitif), atau {@code HR_ADMIN} pada langkah yang sudah {@code OVERDUE}.
     *
     * @param actor          pengguna yang memproses approval
     * @param leaveRequestId ID pengajuan cuti
     * @param req            aksi dan alasan (wajib untuk {@code REQUEST_REVISION} &amp; {@code REJECT})
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ip             IP klien
     * @param ua             User-Agent klien
     * @return data {@link LeaveRequestRow} terbaru
     * @throws AccessDeniedException jika aktor bukan approver, delegate aktif, atau HR pada step {@code OVERDUE}
     */
    public LeaveRequestRow processApproval(
            HrisSessionPrincipal actor, long leaveRequestId, ApprovalActionRequest req,
            UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "leave");
        String action = req.action().trim().toUpperCase(Locale.ROOT);
        if (("REQUEST_REVISION".equals(action) || "REJECT".equals(action))
                && (req.reason() == null || req.reason().isBlank())) {
            throw new IllegalArgumentException("Alasan wajib diisi untuk aksi " + action + ".");
        }

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/leaves/" + leaveRequestId + "/approval",
                    action + "|" + req.reason(), IdempotencyScope.ATTENDANCE_WORKFLOW,
                    () -> {
                        LeaveRequestRow leave = repository.findRequestById(actor.tenantId(), leaveRequestId)
                                .orElseThrow(() -> new ResourceNotFoundException("Pengajuan cuti tidak ditemukan."));
                        if (periodLockChecker.isDateLocked(actor.tenantId(), null, leave.startDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Approval pada periode LOCKED/CLOSED ditolak.");
                        }

                        List<ApprovalStepRow> steps = repository.findApprovalSteps(actor.tenantId(), "LEAVE_REQUEST", leaveRequestId);
                        ApprovalStepRow currentStep = steps.stream()
                                .filter(s -> "PENDING".equals(s.status()) || "OVERDUE".equals(s.status()))
                                .findFirst()
                                .orElseThrow(() -> new ConflictException("NO_PENDING_STEP", "Tidak ada langkah approval aktif."));

                        Instant now = Instant.now(clock);
                        LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
                        Long delegatedFrom = null;
                        Long escalatedFrom = null;

                        if (currentStep.assignedApproverUserId() != actor.userId()) {
                            if (repository.hasActiveDelegation(actor.tenantId(), currentStep.assignedApproverUserId(), actor.userId(), today)) {
                                delegatedFrom = currentStep.assignedApproverUserId();
                            } else if ("OVERDUE".equals(currentStep.status()) && actor.roles().contains("HR_ADMIN")) {
                                escalatedFrom = currentStep.assignedApproverUserId();
                            } else {
                                throw new AccessDeniedException("Anda tidak berwenang memproses pengajuan ini.");
                            }
                        }

                        var currentState = LeaveStateMachine.fromCode(leave.status());
                        if ("APPROVE".equals(action)) {
                            repository.updateApprovalStep(
                                    actor.tenantId(), currentStep.id(), "APPROVED", actor.userId(),
                                    delegatedFrom, escalatedFrom, req.reason(), now
                            );
                            boolean isFinalLevel = currentStep.level() >= steps.size();
                            if (isFinalLevel) {
                                var nextState = LeaveStateMachine.transition(currentState, LeaveStateMachine.Trigger.APPROVE_FINAL);
                                repository.updateRequestStatus(actor.tenantId(), leaveRequestId, nextState.code(), null, null, actor.userId(), now);
                                deductReservedBalance(actor.tenantId(), leave, actor.userId(), now);
                            }
                        } else if ("REQUEST_REVISION".equals(action)) {
                            var nextState = LeaveStateMachine.transition(currentState, LeaveStateMachine.Trigger.REQUEST_REVISION);
                            repository.updateApprovalStep(
                                    actor.tenantId(), currentStep.id(), "NEED_REVISION", actor.userId(),
                                    delegatedFrom, escalatedFrom, req.reason().trim(), now
                            );
                            repository.updateRequestStatus(
                                    actor.tenantId(), leaveRequestId, nextState.code(),
                                    now.plus(Duration.ofDays(3)), null, actor.userId(), now
                            );
                        } else if ("REJECT".equals(action)) {
                            var nextState = LeaveStateMachine.transition(currentState, LeaveStateMachine.Trigger.REJECT);
                            repository.updateApprovalStep(
                                    actor.tenantId(), currentStep.id(), "REJECTED", actor.userId(),
                                    delegatedFrom, escalatedFrom, req.reason().trim(), now
                            );
                            repository.updateRequestStatus(actor.tenantId(), leaveRequestId, nextState.code(), null, null, actor.userId(), now);
                            releaseReservedBalance(actor.tenantId(), leave, "RELEASE", actor.userId(), now);
                        } else {
                            throw new IllegalArgumentException("Aksi approval tidak valid: " + action);
                        }

                        recordAudit(actor, null, action, "leave_request", String.valueOf(leaveRequestId),
                                Map.of("status", leave.status()),
                                Map.of("delegatedFrom", String.valueOf(delegatedFrom), "escalatedFrom", String.valueOf(escalatedFrom)),
                                req.reason(), ip, ua);

                        LeaveRequestRow updated = repository.findRequestById(actor.tenantId(), leaveRequestId).orElseThrow();
                        return new IdempotencyService.IdempotencyResult(200, objectMapper.writeValueAsString(updated), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), LeaveRequestRow.class);
        });
    }

    public LeaveRequestRow resubmitRevisedRequest(
            HrisSessionPrincipal actor, long leaveRequestId, ResubmitLeaveRequest req,
            UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "leave");
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/leaves/" + leaveRequestId + "/resubmit",
                    req.reason().trim(), IdempotencyScope.ATTENDANCE_WORKFLOW,
                    () -> {
                        LeaveRequestRow leave = repository.findRequestById(actor.tenantId(), leaveRequestId)
                                .orElseThrow(() -> new ResourceNotFoundException("Pengajuan cuti tidak ditemukan."));
                        var next = LeaveStateMachine.transition(
                                LeaveStateMachine.fromCode(leave.status()), LeaveStateMachine.Trigger.RESUBMIT
                        );
                        Instant now = Instant.now(clock);
                        repository.updateRequestStatus(actor.tenantId(), leaveRequestId, next.code(), null, req.reason().trim(), actor.userId(), now);
                        repository.resetStepsToPending(actor.tenantId(), "LEAVE_REQUEST", leaveRequestId, actor.userId(), now);
                        recordAudit(actor, null, "RESUBMIT", "leave_request", String.valueOf(leaveRequestId),
                                Map.of("status", "NEED_REVISION"), Map.of("status", "PENDING"), req.reason().trim(), ip, ua);
                        LeaveRequestRow updated = repository.findRequestById(actor.tenantId(), leaveRequestId).orElseThrow();
                        return new IdempotencyService.IdempotencyResult(200, objectMapper.writeValueAsString(updated), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), LeaveRequestRow.class);
        });
    }

    public void cancelApprovedLeave(
            HrisSessionPrincipal actor, long leaveRequestId, CancelLeaveRequest req,
            UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "leave");
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/leaves/" + leaveRequestId + "/cancel",
                    req.reason().trim(), IdempotencyScope.ATTENDANCE_WORKFLOW,
                    () -> {
                        LeaveRequestRow leave = repository.findRequestById(actor.tenantId(), leaveRequestId)
                                .orElseThrow(() -> new ResourceNotFoundException("Pengajuan cuti tidak ditemukan."));
                        if (periodLockChecker.isDateLocked(actor.tenantId(), null, leave.startDate())) {
                            throw new ConflictException("PERIOD_LOCKED", "Pembatalan pada periode LOCKED/PAID ditolak.");
                        }
                        Instant now = Instant.now(clock);
                        LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
                        if (!leave.startDate().isAfter(today) && !actor.roles().contains("HR_ADMIN") && !actor.roles().contains("SYSTEM_ADMIN")) {
                            throw new AccessDeniedException("Pembatalan cuti lewat hari-H hanya boleh dilakukan HR_ADMIN.");
                        }
                        var next = LeaveStateMachine.transition(
                                LeaveStateMachine.fromCode(leave.status()), LeaveStateMachine.Trigger.CANCEL
                        );
                        repository.updateRequestStatus(actor.tenantId(), leaveRequestId, next.code(), null, req.reason().trim(), actor.userId(), now);

                        if ("APPROVED".equals(leave.status())) {
                            LeaveTypeRow lt = repository.findLeaveTypeById(actor.tenantId(), leave.leaveTypeId()).orElseThrow();
                            if ("QUOTA_PAID".equals(lt.behaviorCategory())) {
                                LeaveBalanceRow bal = repository.lockAndFindBalance(
                                        actor.tenantId(), leave.employmentId(), lt.id(), leave.startDate().getYear()
                                ).orElseThrow();
                                repository.updateBalance(
                                        actor.tenantId(), bal.id(), bal.entitled(),
                                        bal.used().subtract(leave.totalDays()), bal.reserved(), actor.userId(), now
                                );
                                repository.insertLedger(
                                        actor.tenantId(), bal.id(), "REVERSAL", leave.totalDays(),
                                        "leave_request", leave.id(), req.reason().trim(), actor.userId(), now
                                );
                            }
                        } else if ("PENDING".equals(leave.status()) || "NEED_REVISION".equals(leave.status())) {
                            releaseReservedBalance(actor.tenantId(), leave, "RELEASE", actor.userId(), now);
                        }

                        recordAudit(actor, null, "CANCEL", "leave_request", String.valueOf(leaveRequestId),
                                Map.of("status", leave.status()), Map.of("status", "CANCELLED"), req.reason().trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(200, "{\"cancelled\":true}", false);
                    }
            );
            return null;
        });
    }

    /**
     * Mendaftarkan delegasi approval non-transitif dengan validasi anti self-delegation,
     * anti circular delegation, dan penolakan delegate yang tidak aktif/sedang proses exit.
     *
     * @param actor          pengguna yang membuat delegasi
     * @param req            data delegator, delegate, jenis request, dan rentang tanggal
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ip             IP klien
     * @param ua             User-Agent klien
     * @return ID delegasi yang tersimpan
     * @throws ConflictException jika delegate tidak aktif/sedang exit atau membentuk circular delegation
     */
    public long createDelegation(
            HrisSessionPrincipal actor, CreateDelegationRequest req, UUID idempotencyKey, String ip, String ua
    ) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "leave");
        if (req.delegatorUserId().equals(req.delegateUserId())) {
            throw new IllegalArgumentException("Self-delegation tidak diizinkan.");
        }
        if (req.endDate().isBefore(req.startDate())) {
            throw new IllegalArgumentException("endDate delegasi tidak boleh sebelum startDate.");
        }
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey, "POST /api/v1/leaves/delegations",
                    req.delegatorUserId() + "|" + req.delegateUserId() + "|" + req.startDate() + "|" + req.endDate(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        if (!repository.isUserActiveForDelegation(actor.tenantId(), req.delegateUserId())) {
                            throw new ConflictException("DELEGATE_INACTIVE", "Penerima delegasi tidak aktif atau sedang proses exit.");
                        }
                        LocalDate today = Instant.now(clock).atZone(ZoneOffset.UTC).toLocalDate();
                        if (repository.hasActiveDelegation(actor.tenantId(), req.delegateUserId(), req.delegatorUserId(), today)) {
                            throw new ConflictException("CIRCULAR_DELEGATION", "Circular delegation tidak diizinkan.");
                        }
                        long id = repository.insertDelegation(
                                actor.tenantId(), req.delegatorUserId(), req.delegateUserId(),
                                objectMapper.writeValueAsString(req.requestTypes()),
                                req.startDate(), req.endDate(), actor.userId(), Instant.now(clock)
                        );
                        recordAudit(actor, null, "CREATE", "approval_delegation", String.valueOf(id), null,
                                Map.of("delegator", req.delegatorUserId(), "delegate", req.delegateUserId()), null, ip, ua);
                        return new IdempotencyService.IdempotencyResult(201, "{\"id\":" + id + "}", false);
                    }
            );
            return objectMapper.readTree(res.responseBodyJson()).get("id").asLong();
        });
    }

    public List<LeaveRequestRow> listRequests(HrisSessionPrincipal actor, int page, int size) {
        moduleAccessService.requireModuleEnabled(actor.tenantId(), null, "leave");
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listRequests(actor.tenantId(), safeSize, Math.max(page, 0) * safeSize)
        );
    }

    public int expireOverdueRevisionsForTenant(long tenantId, Instant now) {
        List<LeaveRequestRow> expired = repository.findExpiredNeedRevision(tenantId, now);
        for (LeaveRequestRow lr : expired) {
            var next = LeaveStateMachine.transition(LeaveStateMachine.fromCode(lr.status()), LeaveStateMachine.Trigger.EXPIRE_REVISION);
            repository.updateRequestStatus(tenantId, lr.id(), next.code(), null, "Melewati batas waktu revisi", 0L, now);
            releaseReservedBalance(tenantId, lr, "RELEASE", 0L, now);
        }
        List<Long> overdueIds = repository.findOverdueLeaveIds(tenantId, now);
        for (Long id : overdueIds) {
            repository.markPendingStepOverdue(tenantId, "LEAVE_REQUEST", id, now);
            outboxService.enqueue(new NotificationOutboxService.EnqueueCommand(
                    tenantId, null, "LEAVE_SLA_OVERDUE", NotificationOutboxService.Channel.IN_APP,
                    "leave_request:" + id, Map.of("leaveRequestId", id, "status", "OVERDUE"),
                    UUID.randomUUID().toString()
            ));
        }
        return expired.size() + overdueIds.size();
    }

    private void deductReservedBalance(long tenantId, LeaveRequestRow leave, long actorId, Instant now) {
        LeaveTypeRow lt = repository.findLeaveTypeById(tenantId, leave.leaveTypeId()).orElseThrow();
        if (!"QUOTA_PAID".equals(lt.behaviorCategory())) {
            return;
        }
        LeaveBalanceRow bal = repository.lockAndFindBalance(
                tenantId, leave.employmentId(), lt.id(), leave.startDate().getYear()
        ).orElseThrow();
        repository.updateBalance(
                tenantId, bal.id(), bal.entitled(),
                bal.used().add(leave.totalDays()), bal.reserved().subtract(leave.totalDays()), actorId, now
        );
        repository.insertLedger(
                tenantId, bal.id(), "DEDUCT", leave.totalDays().negate(),
                "leave_request", leave.id(), "Approved deduction", actorId, now
        );
    }

    private void releaseReservedBalance(long tenantId, LeaveRequestRow leave, String entryType, long actorId, Instant now) {
        LeaveTypeRow lt = repository.findLeaveTypeById(tenantId, leave.leaveTypeId()).orElseThrow();
        if (!"QUOTA_PAID".equals(lt.behaviorCategory())) {
            return;
        }
        LeaveBalanceRow bal = repository.lockAndFindBalance(
                tenantId, leave.employmentId(), lt.id(), leave.startDate().getYear()
        ).orElseThrow();
        repository.updateBalance(
                tenantId, bal.id(), bal.entitled(),
                bal.used(), bal.reserved().subtract(leave.totalDays()).max(BigDecimal.ZERO), actorId, now
        );
        repository.insertLedger(
                tenantId, bal.id(), entryType, leave.totalDays(),
                "leave_request", leave.id(), "Release reserved balance", actorId, now
        );
    }

    private static void validateOverlapMatrix(String newKind, List<LeaveRequestRow> existing) {
        for (LeaveRequestRow ex : existing) {
            if ("FULL_DAY".equals(newKind) || "FULL_DAY".equals(ex.requestKind())) {
                throw new ConflictException("LEAVE_OVERLAP", "Bentrok dengan pengajuan cuti penuh (" + ex.status() + ").");
            }
            if (newKind.equals(ex.requestKind())) {
                throw new ConflictException("LEAVE_OVERLAP", "Duplikat tipe pengajuan pada tanggal yang sama.");
            }
            boolean allowedPair = ("LATE_IN".equals(newKind) && "EARLY_OUT".equals(ex.requestKind()))
                    || ("EARLY_OUT".equals(newKind) && "LATE_IN".equals(ex.requestKind()))
                    || ("HALF_DAY_START".equals(newKind) && "EARLY_OUT".equals(ex.requestKind()))
                    || ("EARLY_OUT".equals(newKind) && "HALF_DAY_START".equals(ex.requestKind()))
                    || ("HALF_DAY_END".equals(newKind) && "LATE_IN".equals(ex.requestKind()))
                    || ("LATE_IN".equals(newKind) && "HALF_DAY_END".equals(ex.requestKind()));
            if (!allowedPair) {
                throw new ConflictException("LEAVE_MATRIX_CONFLICT",
                        "Kombinasi " + newKind + " dan " + ex.requestKind() + " tidak diizinkan pada hari yang sama.");
            }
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
