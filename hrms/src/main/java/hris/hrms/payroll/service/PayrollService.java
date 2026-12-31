package hris.hrms.payroll.service;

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
import hris.hrms.compensation.repository.CompensationRepository;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.employee.port.DocumentStoragePort;
import hris.hrms.exitclearance.service.ExitClearanceService;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.notification.NotificationOutboxService;
import hris.hrms.notification.NotificationOutboxService.Channel;
import hris.hrms.notification.NotificationOutboxService.EnqueueCommand;
import hris.hrms.payroll.domain.PayrollModels.*;
import hris.hrms.payroll.domain.PayrollStateMachine;
import hris.hrms.payroll.dto.PayrollDtos.*;
import hris.hrms.payroll.repository.PayrollRepository;
import hris.hrms.payroll.repository.PayrollRepository.BankExportRow;
import hris.hrms.payroll.repository.PayrollRepository.EmploymentPayrollCandidate;
import hris.hrms.payroll.repository.PayrollRepository.PriorTaxStats;
import hris.hrms.payroll.service.ProrataCalculator.CompensationSegment;
import hris.hrms.payroll.service.ProrataCalculator.ProrataMethod;
import hris.hrms.payroll.tax.Pph21TaxCalculator;
import hris.hrms.payroll.tax.TaxModels.BpjsCalculationResult;
import hris.hrms.payroll.tax.TaxModels.TaxCalculationInput;
import hris.hrms.payroll.tax.TaxModels.TaxCalculationResult;
import hris.hrms.payroll.tax.TaxModels.TaxCategory;
import hris.hrms.payroll.tax.TaxModels.TaxMethod;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class PayrollService {

    private static final String MODULE_CODE = "payroll";

    private final PayrollRepository repository;
    private final CompensationRepository compensationRepository;
    private final Pph21TaxCalculator taxCalculator;
    private final ProrataCalculator prorataCalculator;
    private final ExitClearanceService exitClearanceService;
    private final DocumentStoragePort documentStoragePort;
    private final NotificationOutboxService notificationOutboxService;
    private final TenantRlsService tenantRlsService;
    private final ModuleAccessService moduleAccessService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PayrollService(
            PayrollRepository repository,
            CompensationRepository compensationRepository,
            Pph21TaxCalculator taxCalculator,
            ProrataCalculator prorataCalculator,
            ExitClearanceService exitClearanceService,
            DocumentStoragePort documentStoragePort,
            NotificationOutboxService notificationOutboxService,
            TenantRlsService tenantRlsService,
            ModuleAccessService moduleAccessService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.compensationRepository = Objects.requireNonNull(compensationRepository);
        this.taxCalculator = Objects.requireNonNull(taxCalculator);
        this.prorataCalculator = Objects.requireNonNull(prorataCalculator);
        this.exitClearanceService = Objects.requireNonNull(exitClearanceService);
        this.documentStoragePort = Objects.requireNonNull(documentStoragePort);
        this.notificationOutboxService = Objects.requireNonNull(notificationOutboxService);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public PayrollPeriodRow createPeriod(
            HrisSessionPrincipal actor,
            CreatePayrollPeriodRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollOfficer(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), request.companyId(), MODULE_CODE);
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/payroll/periods",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        Set<LocalDate> holidays = repository.findHolidaysInRange(
                                actor.tenantId(), request.companyId(),
                                request.payDate().minusDays(10), request.payDate());
                        LocalDate adjustedPayDate = adjustPayDateToPreviousWorkday(request.payDate(), holidays);
                        String code = String.format("%d-%02d-%d", request.periodYear(), request.periodMonth(), request.periodSeq());
                        long id = repository.insertPeriod(
                                actor.tenantId(), request.companyId(), request.payGroupId(),
                                request.periodYear(), request.periodMonth(), request.periodSeq(), code,
                                request.attendanceStart(), request.attendanceCutoff(),
                                request.payPeriodStart(), request.payPeriodEnd(), adjustedPayDate, actor.userId());
                        PayrollPeriodRow created = repository.findPeriodById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), request.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_PERIOD_CREATED",
                                "payroll_period", String.valueOf(id),
                                null, Map.of("periodCode", code, "payDate", adjustedPayDate.toString()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(created), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollPeriodRow.class);
        });
    }

    public List<PayrollPeriodRow> listPeriods(HrisSessionPrincipal actor, Long companyId, int page, int size) {
        requirePayrollRead(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), companyId, MODULE_CODE);
            return repository.listPeriods(actor.tenantId(), companyId, safeSize, Math.max(page, 0) * safeSize);
        });
    }

    public PayrollRunRow createRun(
            HrisSessionPrincipal actor,
            CreatePayrollRunRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollOfficer(actor);
        String runType = request.runType().trim().toUpperCase();
        if (!Set.of("REGULAR", "OFF_CYCLE").contains(runType)) {
            throw new IllegalArgumentException("runType tidak valid: " + runType);
        }
        String publishMode = request.publishMode() != null && !request.publishMode().isBlank()
                ? request.publishMode().trim().toUpperCase() : "MANUAL";

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollPeriodRow period = repository.findPeriodById(actor.tenantId(), request.payrollPeriodId())
                    .orElseThrow(() -> new ResourceNotFoundException("Periode payroll tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), period.companyId(), MODULE_CODE);

            if ("REGULAR".equals(runType) && repository.existsActiveRegularRun(
                    actor.tenantId(), period.companyId(), period.payGroupId(), period.id())) {
                throw new ConflictException("DUPLICATE_REGULAR_RUN",
                        "Sudah terdapat payroll run REGULAR aktif untuk periode & pay group ini.");
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/payroll/runs",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        String code = request.runCode() != null && !request.runCode().isBlank()
                                ? request.runCode().trim()
                                : period.periodCode() + "-" + runType + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
                        long id = repository.insertRun(
                                actor.tenantId(), period.companyId(), period.payGroupId(), period.id(),
                                runType, code, publishMode, request.scheduledPublishAt(), actor.userId());
                        PayrollRunRow created = repository.findRunById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), period.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_RUN_CREATED",
                                "payroll_run", String.valueOf(id),
                                null, Map.of("runCode", code, "runType", runType),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(created), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollRunRow.class);
        });
    }

    public List<PayrollRunRow> listRuns(HrisSessionPrincipal actor, Long companyId, Long periodId, int page, int size) {
        requirePayrollRead(actor);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            moduleAccessService.requireModuleEnabled(actor.tenantId(), companyId, MODULE_CODE);
            return repository.listRuns(actor.tenantId(), companyId, periodId, safeSize, Math.max(page, 0) * safeSize);
        });
    }

    public PayrollRunDetailResponse getRunDetail(HrisSessionPrincipal actor, long runId) {
        requirePayrollRead(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), run.companyId(), MODULE_CODE);
            return new PayrollRunDetailResponse(
                    run,
                    repository.listRunEmployees(actor.tenantId(), runId),
                    repository.listRunLines(actor.tenantId(), runId),
                    repository.listRunSnapshots(actor.tenantId(), runId)
            );
        });
    }

    /**
     * Menghitung seluruh komponen gaji, BPJS, PPh 21, dan THP per karyawan pada satu {@code payroll_run}
     * dengan tetap menjaga snapshot pajak/prorata sebelum status dikunci.
     *
     * @param actor          pengguna {@code PAYROLL_OFFICER} yang menjalankan kalkulasi
     * @param runId          ID payroll run target
     * @param request        opsi metode prorata, pembagi tetap, dan kelipatan pembulatan
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ipAddress      IP klien untuk audit log
     * @param userAgent      User-Agent klien untuk audit log
     * @return ringkasan run beserta daftar karyawan dan rincian baris komponen
     * @throws ResourceNotFoundException jika run atau periode payroll tidak ditemukan
     * @throws ConflictException         jika transisi status run tidak mengizinkan kalkulasi ulang
     */
    public PayrollRunDetailResponse calculateRun(
            HrisSessionPrincipal actor,
            long runId,
            CalculatePayrollRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollOfficer(actor);
        ProrataMethod prorataMethod = request != null && request.prorataMethod() != null && !request.prorataMethod().isBlank()
                ? ProrataMethod.valueOf(request.prorataMethod().trim().toUpperCase())
                : ProrataMethod.WORKING_DAYS;
        int fixedDivisor = request != null && request.fixedDivisor() != null ? request.fixedDivisor() : 30;
        int roundingMultiple = request != null && request.roundingMultiple() != null ? request.roundingMultiple() : 1;

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), run.companyId(), MODULE_CODE);
            PayrollStateMachine.transitionRun(run.status(), "CALCULATED");

            PayrollPeriodRow period = repository.lockPeriodForUpdate(actor.tenantId(), run.payrollPeriodId())
                    .orElseThrow(() -> new ResourceNotFoundException("Periode payroll tidak ditemukan."));

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/payroll/runs/" + runId + "/calculate",
                    toJson(request != null ? request : new CalculatePayrollRequest(null, null, null, null, false)),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.clearRunCalculation(actor.tenantId(), runId);
                        Set<LocalDate> holidays = repository.findHolidaysInRange(
                                actor.tenantId(), run.companyId(), period.payPeriodStart(), period.payPeriodEnd());
                        List<EmploymentPayrollCandidate> candidates = repository.findCandidates(
                                actor.tenantId(), run.companyId(), run.payGroupId(),
                                period.payPeriodStart(), period.payPeriodEnd(),
                                request != null ? request.employmentIds() : null);

                        Map<Long, PayrollComponentRow> componentCache = new LinkedHashMap<>();
                        for (PayrollComponentRow comp : compensationRepository.listComponents(actor.tenantId(), run.companyId(), false)) {
                            componentCache.put(comp.id(), comp);
                        }

                        BigDecimal runTotalGross = BigDecimal.ZERO;
                        BigDecimal runTotalDed = BigDecimal.ZERO;
                        BigDecimal runTotalNet = BigDecimal.ZERO;

                        for (EmploymentPayrollCandidate emp : candidates) {
                            List<CompensationAssignmentRow> assignments = compensationRepository.findEffectiveAssignmentsInRange(
                                    actor.tenantId(), emp.employmentId(), period.payPeriodStart(), period.payPeriodEnd());

                            Map<Long, List<CompensationSegment>> byComponent = new LinkedHashMap<>();
                            for (CompensationAssignmentRow ca : assignments) {
                                byComponent.computeIfAbsent(ca.payrollComponentId(), k -> new ArrayList<>())
                                        .add(new CompensationSegment(ca.effectiveDate(), ca.endDate(), ca.amount()));
                            }

                            BigDecimal empGross = BigDecimal.ZERO;
                            BigDecimal empTaxableGross = BigDecimal.ZERO;
                            BigDecimal empTaxableNettPart = BigDecimal.ZERO;
                            BigDecimal empTaxableGrossUpPart = BigDecimal.ZERO;
                            BigDecimal empBpjsBasis = BigDecimal.ZERO;
                            BigDecimal empTaxDeductiblePension = BigDecimal.ZERO;

                            record PendingDeduction(Long compId, String code, String name, String category, BigDecimal amount, int priority, Long refPeriodId, String notes) {}
                            List<PendingDeduction> voluntaryDeductions = new ArrayList<>();

                            for (Map.Entry<Long, List<CompensationSegment>> entry : byComponent.entrySet()) {
                                PayrollComponentRow comp = componentCache.get(entry.getKey());
                                if (comp == null) continue;
                                // Sort segments & normalize contiguous end dates
                                List<CompensationSegment> rawSegs = entry.getValue();
                                List<CompensationSegment> normalizedSegs = new ArrayList<>();
                                for (int i = 0; i < rawSegs.size(); i++) {
                                    CompensationSegment cur = rawSegs.get(i);
                                    LocalDate segEnd = cur.effectiveTo();
                                    if (segEnd == null && i + 1 < rawSegs.size()) {
                                        segEnd = rawSegs.get(i + 1).effectiveFrom().minusDays(1);
                                    }
                                    normalizedSegs.add(new CompensationSegment(cur.effectiveFrom(), segEnd, cur.monthlyAmount()));
                                }

                                BigDecimal amt = prorataCalculator.calculateSegmentedAmount(
                                        normalizedSegs, period.payPeriodStart(), period.payPeriodEnd(),
                                        emp.joinDate(), emp.endDate(), prorataMethod, fixedDivisor, holidays,
                                        comp.isProrated(), roundingMultiple);
                                if (amt.compareTo(BigDecimal.ZERO) <= 0) continue;

                                if ("FIXED_EARNING".equals(comp.category()) || "VARIABLE_EARNING".equals(comp.category())) {
                                    repository.insertPayrollLine(actor.tenantId(), runId, emp.employmentId(), comp.id(),
                                            comp.componentCode(), comp.name(), comp.category(), amt, BigDecimal.ZERO, null, null, actor.userId());
                                    empGross = empGross.add(amt);
                                    if (comp.isTaxable()) {
                                        empTaxableGross = empTaxableGross.add(amt);
                                        String effectiveMethod = comp.taxMethodOverride() != null ? comp.taxMethodOverride() : emp.taxMethod();
                                        if ("NETT".equals(effectiveMethod)) {
                                            empTaxableNettPart = empTaxableNettPart.add(amt);
                                        } else if ("GROSS_UP".equals(effectiveMethod)) {
                                            empTaxableGrossUpPart = empTaxableGrossUpPart.add(amt);
                                        }
                                    }
                                    if (comp.isBpjsBasis()) {
                                        empBpjsBasis = empBpjsBasis.add(amt);
                                    }
                                } else {
                                    if (!"NONE".equals(comp.taxDeductionType())) {
                                        empTaxDeductiblePension = empTaxDeductiblePension.add(amt);
                                    }
                                    voluntaryDeductions.add(new PendingDeduction(
                                            comp.id(), comp.componentCode(), comp.name(), comp.category(),
                                            amt, comp.priorityOrder(), null, null));
                                }
                            }

                            // Approved payroll_adjustment (rapel)
                            for (PayrollAdjustmentRow adj : repository.findApprovedPendingAdjustments(actor.tenantId(), emp.employmentId(), runId)) {
                                PayrollComponentRow comp = componentCache.get(adj.payrollComponentId());
                                if (comp == null) continue;
                                repository.insertPayrollLine(
                                        actor.tenantId(), runId, emp.employmentId(), comp.id(),
                                        comp.componentCode(), comp.name() + " (Adjustment)", comp.category(),
                                        adj.amount(), BigDecimal.ZERO, adj.referencePeriodId(), adj.reason(), actor.userId());
                                if ("FIXED_EARNING".equals(comp.category()) || "VARIABLE_EARNING".equals(comp.category())) {
                                    empGross = empGross.add(adj.amount());
                                    if (comp.isTaxable()) {
                                        empTaxableGross = empTaxableGross.add(adj.amount());
                                    }
                                }
                                repository.markAdjustmentApplied(actor.tenantId(), adj.id(), runId, actor.userId());
                            }

                            // BPJS
                            BpjsCalculationResult bpjs = taxCalculator.calculateBpjs(empBpjsBasis, period.payDate());
                            if (bpjs.employeeTotal().compareTo(BigDecimal.ZERO) > 0) {
                                repository.insertPayrollLine(actor.tenantId(), runId, emp.employmentId(), null,
                                        "BPJS_EMP", "BPJS Karyawan (JHT/JP/KES)", "STATUTORY_DEDUCTION",
                                        bpjs.employeeTotal(), BigDecimal.ZERO, null, null, actor.userId());
                            }

                            // PPh 21
                            boolean isExitingFinal = (request != null && request.finalPayrollForExiting())
                                    || (emp.endDate() != null && !emp.endDate().isAfter(period.payPeriodEnd()));
                            PriorTaxStats sameMonthPrior = repository.findPriorSameMonthTaxStats(
                                    actor.tenantId(), emp.employmentId(), period.periodYear(), period.periodMonth(), runId);
                            PriorTaxStats ytdPrior = repository.findYtdTaxStats(
                                    actor.tenantId(), emp.employmentId(), period.periodYear(), period.periodMonth(), runId);

                            BigDecimal annualJobExpense = BigDecimal.ZERO;
                            if (isExitingFinal || period.periodMonth() == 12) {
                                BigDecimal totalAnnualGross = ytdPrior.grossSum().add(empTaxableGross);
                                BigDecimal fivePct = totalAnnualGross.multiply(new BigDecimal("0.05")).setScale(0, RoundingMode.HALF_UP);
                                annualJobExpense = fivePct.min(new BigDecimal("6000000"))
                                        .add(bpjs.jhtEmployee()).add(bpjs.jpEmployee()).add(empTaxDeductiblePension);
                            }

                            TaxMethod resolvedTaxMethod = empTaxableNettPart.compareTo(BigDecimal.ZERO) > 0 && empTaxableGrossUpPart.compareTo(BigDecimal.ZERO) > 0
                                    ? TaxMethod.MIX
                                    : TaxMethod.valueOf(emp.taxMethod());

                            TaxCalculationResult taxRes = taxCalculator.calculate(new TaxCalculationInput(
                                    TaxCategory.valueOf(emp.taxCategory()),
                                    resolvedTaxMethod,
                                    emp.ptkpStatus(),
                                    period.payDate(),
                                    period.periodMonth(),
                                    isExitingFinal,
                                    empTaxableGross,
                                    empTaxableGrossUpPart,
                                    empTaxableNettPart,
                                    sameMonthPrior.grossSum(),
                                    sameMonthPrior.taxSum(),
                                    ytdPrior.grossSum(),
                                    annualJobExpense,
                                    ytdPrior.taxSum()
                            ));

                            if (taxRes.taxAllowanceGrossUp().compareTo(BigDecimal.ZERO) > 0) {
                                repository.insertPayrollLine(actor.tenantId(), runId, emp.employmentId(), null,
                                        "TAX_ALLOWANCE", "Tunjangan Pajak PPh 21 (Gross-Up)", "VARIABLE_EARNING",
                                        taxRes.taxAllowanceGrossUp(), BigDecimal.ZERO, null, null, actor.userId());
                                empGross = empGross.add(taxRes.taxAllowanceGrossUp());
                                empTaxableGross = empTaxableGross.add(taxRes.taxAllowanceGrossUp());
                            }
                            if (taxRes.employeeDeductedTax().compareTo(BigDecimal.ZERO) != 0) {
                                repository.insertPayrollLine(actor.tenantId(), runId, emp.employmentId(), null,
                                        "PPH21", "PPh 21 (" + taxRes.schemeUsed() + ")", "STATUTORY_DEDUCTION",
                                        taxRes.employeeDeductedTax(), BigDecimal.ZERO, null, null, actor.userId());
                            }

                            // Proteksi THP non-negatif: potongan wajib (BPJS + PPh 21) diprioritaskan lebih dulu,
                            // lalu potongan sukarela diterapkan berurutan sesuai priority_order dan sisanya di-CARRY_FORWARD.
                            BigDecimal statutoryDed = bpjs.employeeTotal().add(taxRes.employeeDeductedTax().max(BigDecimal.ZERO));
                            BigDecimal availableForVoluntary = empGross.subtract(statutoryDed).max(BigDecimal.ZERO);
                            BigDecimal appliedVoluntary = BigDecimal.ZERO;
                            BigDecimal carryForwardTotal = BigDecimal.ZERO;

                            voluntaryDeductions.sort(Comparator.comparingInt(PendingDeduction::priority));
                            for (PendingDeduction vd : voluntaryDeductions) {
                                BigDecimal canDeduct = vd.amount().min(availableForVoluntary);
                                BigDecimal carry = vd.amount().subtract(canDeduct);
                                availableForVoluntary = availableForVoluntary.subtract(canDeduct);
                                appliedVoluntary = appliedVoluntary.add(canDeduct);
                                carryForwardTotal = carryForwardTotal.add(carry);
                                repository.insertPayrollLine(actor.tenantId(), runId, emp.employmentId(), vd.compId(),
                                        vd.code(), vd.name(), vd.category(), canDeduct, carry, vd.refPeriodId(),
                                        carry.compareTo(BigDecimal.ZERO) > 0 ? "CARRY_FORWARD: " + carry : vd.notes(), actor.userId());
                            }

                            BigDecimal totalDed = statutoryDed.add(appliedVoluntary);
                            BigDecimal netPay = empGross.subtract(totalDed);
                            if (taxRes.employeeDeductedTax().compareTo(BigDecimal.ZERO) < 0) {
                                // Refund lebih bayar pajak Desember ditambahkan langsung ke THP karyawan
                                netPay = netPay.add(taxRes.employeeDeductedTax().abs());
                            }

                            // Fallback tax_office_id ke KPP Kantor Pusat bila site_id null (mode Payroll Only) atau belum di-override (P-23)
                            long taxOfficeId = repository.resolveTaxOfficeId(actor.tenantId(), emp.employerCompanyId(), emp.siteId());
                            String snapJson = toJson(Map.of(
                                    "scheme", taxRes.schemeUsed(),
                                    "effectiveRatePercent", taxRes.effectiveRatePercent(),
                                    "prorataMethod", prorataMethod.name(),
                                    "bpjsBasis", empBpjsBasis
                            ));
                            repository.insertRunSnapshot(
                                    actor.tenantId(), runId, emp.employmentId(), emp.siteId(), taxOfficeId,
                                    emp.ptkpStatus(), emp.taxCategory(), resolvedTaxMethod.name(), snapJson, actor.userId());
                            repository.insertRunEmployee(
                                    actor.tenantId(), runId, emp.employmentId(), empGross, empTaxableGross,
                                    taxRes.taxAmount(), bpjs.employeeTotal(), bpjs.employerTotal(),
                                    totalDed, netPay, carryForwardTotal, isExitingFinal, false, null, actor.userId());

                            runTotalGross = runTotalGross.add(empGross);
                            runTotalDed = runTotalDed.add(totalDed);
                            runTotalNet = runTotalNet.add(netPay);
                        }

                        repository.updateRunTotalsAndStatus(
                                actor.tenantId(), runId, "CALCULATED",
                                runTotalGross, runTotalDed, runTotalNet, candidates.size(), actor.userId());

                        PayrollRunDetailResponse detail = new PayrollRunDetailResponse(
                                repository.findRunById(actor.tenantId(), runId).orElseThrow(),
                                repository.listRunEmployees(actor.tenantId(), runId),
                                repository.listRunLines(actor.tenantId(), runId),
                                repository.listRunSnapshots(actor.tenantId(), runId)
                        );
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), run.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_RUN_CALCULATED",
                                "payroll_run", String.valueOf(runId),
                                Map.of("status", run.status()), Map.of("status", "CALCULATED", "employeeCount", candidates.size()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(detail), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollRunDetailResponse.class);
        });
    }

    /**
     * Mengunci {@code payroll_run} ({@code CALCULATED -> LOCKED}) dengan row lock {@code FOR UPDATE}
     * pada {@code payroll_period} untuk mencegah TOCTOU terhadap mutasi harian ({@code C-04}),
     * serta menegakkan {@code HARD_BLOCK} exit clearance untuk final payroll ({@code P-11}).
     *
     * @param actor          pengguna yang mengunci run
     * @param runId          ID payroll run
     * @param request        flag dan alasan override darurat (khusus {@code SYSTEM_ADMIN})
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ipAddress      IP klien
     * @param userAgent      User-Agent klien
     * @return data {@link PayrollRunRow} setelah berstatus {@code LOCKED}
     * @throws ConflictException     jika exit clearance belum selesai tanpa override valid
     * @throws AccessDeniedException jika non-{@code SYSTEM_ADMIN} mencoba override darurat
     */
    public PayrollRunRow lockRun(
            HrisSessionPrincipal actor,
            long runId,
            LockPayrollRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollOfficer(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), run.companyId(), MODULE_CODE);
            PayrollStateMachine.transitionRun(run.status(), "LOCKED");

            // C-04: Row lock FOR UPDATE pada payroll_period
            PayrollPeriodRow period = repository.lockPeriodForUpdate(actor.tenantId(), run.payrollPeriodId()).orElseThrow();

            List<PayrollRunEmployeeRow> emps = repository.listRunEmployees(actor.tenantId(), runId);
            boolean overrideRequested = request != null && request.exitOverride();
            for (PayrollRunEmployeeRow emp : emps) {
                if (emp.isFinalPayroll() && exitClearanceService.isFinalPayrollBlockedInTransaction(actor.tenantId(), emp.employmentId())) {
                    if (!overrideRequested || request.exitOverrideReason() == null || request.exitOverrideReason().isBlank()) {
                        throw new ConflictException("FINAL_PAYROLL_EXIT_BLOCKED",
                                "Final payroll diblokir oleh exit clearance yang belum selesai (HARD_BLOCK).");
                    }
                    if (!actor.roles().contains("SYSTEM_ADMIN")) {
                        throw new AccessDeniedException("Override darurat final payroll hanya diperbolehkan untuk SYSTEM_ADMIN.");
                    }
                }
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/payroll/runs/" + runId + "/lock",
                    toJson(request != null ? request : new LockPayrollRequest(false, null)),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        if (overrideRequested) {
                            for (PayrollRunEmployeeRow emp : emps) {
                                if (emp.isFinalPayroll() && exitClearanceService.isFinalPayrollBlockedInTransaction(actor.tenantId(), emp.employmentId())) {
                                    repository.markExitOverrideOnRunEmployee(
                                            actor.tenantId(), runId, emp.employmentId(), request.exitOverrideReason().trim(), actor.userId());
                                }
                            }
                        }
                        repository.updateRunStatus(actor.tenantId(), runId, "LOCKED", actor.userId());
                        if ("REGULAR".equals(run.runType()) && !"LOCKED".equals(period.status()) && !"CLOSED".equals(period.status())) {
                            repository.updatePeriodStatus(actor.tenantId(), period.id(), "LOCKED", actor.userId());
                        }
                        PayrollRunRow updated = repository.findRunById(actor.tenantId(), runId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), run.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_RUN_LOCKED",
                                "payroll_run", String.valueOf(runId),
                                Map.of("status", run.status()), Map.of("status", updated.status()),
                                overrideRequested ? request.exitOverrideReason().trim() : null,
                                ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollRunRow.class);
        });
    }

    /**
     * Membuka kembali {@code payroll_run} berstatus {@code LOCKED} (belum {@code PAID}) menjadi {@code CALCULATED}
     * beserta pembukaan periode {@code REGULAR} terkait, dengan kewajiban alasan &amp; audit trail ({@code P-08}).
     *
     * @param actor          pengguna {@code PAYROLL_OFFICER} yang melakukan reopen
     * @param runId          ID payroll run
     * @param request        alasan resmi reopen
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ipAddress      IP klien
     * @param userAgent      User-Agent klien
     * @return data {@link PayrollRunRow} setelah dibuka kembali
     * @throws ConflictException jika status run bukan {@code LOCKED}
     */
    public PayrollRunRow reopenRun(
            HrisSessionPrincipal actor,
            long runId,
            ReopenPayrollRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollOfficer(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), run.companyId(), MODULE_CODE);
            if (!"LOCKED".equals(run.status())) {
                throw new ConflictException("REOPEN_NOT_ALLOWED",
                        "REOPEN hanya diperbolehkan untuk run berstatus LOCKED (belum PAID). Status saat ini: " + run.status());
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/payroll/runs/" + runId + "/reopen",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.markRunReopened(actor.tenantId(), runId, request.reason().trim(), actor.userId(), Instant.now(clock));
                        if ("REGULAR".equals(run.runType())) {
                            repository.updatePeriodStatus(actor.tenantId(), run.payrollPeriodId(), "OPEN", actor.userId());
                        }
                        PayrollRunRow updated = repository.findRunById(actor.tenantId(), runId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), run.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_RUN_REOPENED",
                                "payroll_run", String.valueOf(runId),
                                Map.of("status", run.status()), Map.of("status", updated.status()),
                                request.reason().trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollRunRow.class);
        });
    }

    public PayrollRunRow markPaid(
            HrisSessionPrincipal actor,
            long runId,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollOfficer(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), run.companyId(), MODULE_CODE);
            PayrollStateMachine.transitionRun(run.status(), "PAID");

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/payroll/runs/" + runId + "/mark-paid",
                    String.valueOf(runId),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.updateRunStatus(actor.tenantId(), runId, "PAID", actor.userId());
                        if ("REGULAR".equals(run.runType())) {
                            repository.updatePeriodStatus(actor.tenantId(), run.payrollPeriodId(), "CLOSED", actor.userId());
                        }
                        if ("AUTO_ON_PAID".equals(run.publishMode())) {
                            executePublishInternal(run, actor.userId(), Instant.now(clock));
                        }
                        PayrollRunRow updated = repository.findRunById(actor.tenantId(), runId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), run.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_RUN_PAID",
                                "payroll_run", String.valueOf(runId),
                                Map.of("status", run.status()), Map.of("status", updated.status()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollRunRow.class);
        });
    }

    public PayrollRunRow publishPayslips(
            HrisSessionPrincipal actor,
            long runId,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollOfficer(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), run.companyId(), MODULE_CODE);
            if (!"PAID".equals(run.status()) && !"CLOSED".equals(run.status())) {
                throw new ConflictException("PAYSLIP_PUBLISH_BLOCKED",
                        "Slip gaji hanya dapat di-PUBLISH setelah run berstatus PAID atau CLOSED.");
            }
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/payroll/runs/" + runId + "/publish",
                    String.valueOf(runId),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        executePublishInternal(run, actor.userId(), Instant.now(clock));
                        PayrollRunRow updated = repository.findRunById(actor.tenantId(), runId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), run.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYSLIP_PUBLISHED",
                                "payroll_run", String.valueOf(runId),
                                null, Map.of("publishedAt", updated.publishedAt().toString()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollRunRow.class);
        });
    }

    public PayslipDocumentRow getPublishedPayslipForEmployee(long tenantId, long runId, long employmentId) {
        return tenantRlsService.executeInTenantTransaction(tenantId, () ->
                repository.findPublishedPayslip(tenantId, runId, employmentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Slip gaji belum dirilis atau tidak ditemukan.")));
    }

    public PayrollRunRow cancelRun(
            HrisSessionPrincipal actor,
            long runId,
            CancelPayrollRunRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollOfficer(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), run.companyId(), MODULE_CODE);
            if ("LOCKED".equals(run.status()) || "PAID".equals(run.status()) || "CLOSED".equals(run.status())) {
                throw new ConflictException("PAYROLL_RUN_IMMUTABLE",
                        "Payroll run berstatus " + run.status() + " bersifat IMMUTABLE dan tidak dapat dihapus/dibatalkan.");
            }
            PayrollStateMachine.transitionRun(run.status(), "CANCELLED");
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/payroll/runs/" + runId + "/cancel",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.markRunCancelled(actor.tenantId(), runId, request.reason().trim(), actor.userId());
                        PayrollRunRow updated = repository.findRunById(actor.tenantId(), runId).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), run.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_RUN_CANCELLED",
                                "payroll_run", String.valueOf(runId),
                                Map.of("status", run.status()), Map.of("status", "CANCELLED"),
                                request.reason().trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollRunRow.class);
        });
    }

    public PayrollAdjustmentRow createAdjustment(
            HrisSessionPrincipal actor,
            CreateAdjustmentRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requirePayrollOfficer(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollPeriodRow refPeriod = repository.findPeriodById(actor.tenantId(), request.referencePeriodId())
                    .orElseThrow(() -> new ResourceNotFoundException("Periode referensi tidak ditemukan."));
            moduleAccessService.requireModuleEnabled(actor.tenantId(), refPeriod.companyId(), MODULE_CODE);
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/payroll/adjustments",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        long id = repository.insertAdjustment(
                                actor.tenantId(), request.employmentId(), request.referencePeriodId(),
                                request.targetRunId(), request.payrollComponentId(), request.amount(),
                                request.reason().trim(), actor.userId());
                        PayrollAdjustmentRow created = repository.findAdjustmentById(actor.tenantId(), id).orElseThrow();
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), refPeriod.companyId(), ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PAYROLL_ADJUSTMENT_CREATED",
                                "payroll_adjustment", String.valueOf(id),
                                null, Map.of("employmentId", request.employmentId(), "referencePeriodId", request.referencePeriodId()),
                                request.reason().trim(), ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(201, toJson(created), false);
                    }
            );
            return fromJson(result.responseBodyJson(), PayrollAdjustmentRow.class);
        });
    }

    public String exportBatchPdfToRustFs(HrisSessionPrincipal actor, long runId, String ipAddress, String userAgent) {
        requirePayrollOfficer(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            List<PayrollRunEmployeeRow> emps = repository.listRunEmployees(actor.tenantId(), runId);
            StringBuilder pdfStub = new StringBuilder("%PDF-1.4\n% Batch Payslip Run ").append(run.runCode()).append("\n");
            for (PayrollRunEmployeeRow e : emps) {
                pdfStub.append(e.employeeCode()).append(" | ").append(e.employeeName())
                        .append(" | NET=").append(e.netPay()).append("\n");
            }
            String storageKey = actor.tenantId() + "/payslips/batch/" + UUID.randomUUID() + ".pdf";
            documentStoragePort.putObject(storageKey, pdfStub.toString().getBytes(StandardCharsets.UTF_8), "application/pdf");
            auditLogService.record(new AuditEventRequest(
                    actor.tenantId(), run.companyId(), ActorType.USER, actor.userId(),
                    primaryRole(actor), null, "BULK_EXPORT",
                    "payroll_run", String.valueOf(runId),
                    null, Map.of("exportType", "BATCH_PDF", "storageKey", storageKey),
                    null, ipAddress, userAgent, correlationId()
            ));
            return storageKey;
        });
    }

    public List<TaxOfficeRecapRow> exportTaxOfficeRecap(HrisSessionPrincipal actor, long runId, String ipAddress, String userAgent) {
        requirePayrollRead(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            List<TaxOfficeRecapRow> recap = repository.findTaxOfficeRecap(actor.tenantId(), runId);
            auditLogService.record(new AuditEventRequest(
                    actor.tenantId(), run.companyId(), ActorType.USER, actor.userId(),
                    primaryRole(actor), null, "BULK_EXPORT",
                    "payroll_run", String.valueOf(runId),
                    null, Map.of("exportType", "TAX_OFFICE_RECAP", "kppCount", recap.size()),
                    null, ipAddress, userAgent, correlationId()
            ));
            return recap;
        });
    }

    public String exportBankCsv(HrisSessionPrincipal actor, long runId, String ipAddress, String userAgent) {
        requirePayrollOfficer(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PayrollRunRow run = repository.findRunById(actor.tenantId(), runId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payroll run tidak ditemukan."));
            List<BankExportRow> rows = repository.findBankExportRows(actor.tenantId(), runId);
            StringBuilder csv = new StringBuilder("employee_code,employee_name,bank_code,account_holder_name,net_pay\n");
            for (BankExportRow r : rows) {
                csv.append(r.employeeCode()).append(",")
                        .append(r.employeeName().replace(",", " ")).append(",")
                        .append(r.bankCode()).append(",")
                        .append(r.accountHolderName().replace(",", " ")).append(",")
                        .append(r.netPay().toPlainString()).append("\n");
            }
            auditLogService.record(new AuditEventRequest(
                    actor.tenantId(), run.companyId(), ActorType.USER, actor.userId(),
                    primaryRole(actor), null, "BULK_EXPORT",
                    "payroll_run", String.valueOf(runId),
                    null, Map.of("exportType", "BANK_CSV", "rowCount", rows.size()),
                    null, ipAddress, userAgent, correlationId()
            ));
            return csv.toString();
        });
    }

    public int publishDueScheduledForTenant(long tenantId, Instant now) {
        List<PayrollRunRow> due = repository.findDueScheduledPublishRuns(tenantId, now);
        for (PayrollRunRow run : due) {
            executePublishInternal(run, 0L, now);
        }
        return due.size();
    }

    private void executePublishInternal(PayrollRunRow run, long actorId, Instant now) {
        List<PayrollRunEmployeeRow> emps = repository.listRunEmployees(run.tenantId(), run.id());
        for (PayrollRunEmployeeRow emp : emps) {
            String key = run.tenantId() + "/payslips/" + run.id() + "/" + UUID.randomUUID() + ".pdf";
            byte[] pdfBytes = ("%PDF-1.4\n% Payslip " + run.runCode() + " " + emp.employeeCode()).getBytes(StandardCharsets.UTF_8);
            documentStoragePort.putObject(key, pdfBytes, "application/pdf");
            repository.upsertPayslipDocument(run.tenantId(), run.id(), emp.employmentId(), key, true, now, actorId);
            // Notifikasi tanpa nominal gaji
            notificationOutboxService.enqueue(new EnqueueCommand(
                    run.tenantId(), run.companyId(), "PAYSLIP_PUBLISHED", Channel.EMAIL,
                    "employment:" + emp.employmentId(),
                    Map.of("runId", run.id(), "runCode", run.runCode(), "essPath", "/ess/payslips/" + run.id()),
                    correlationId()
            ));
        }
        repository.markRunPublished(run.tenantId(), run.id(), now, actorId);
    }

    private static LocalDate adjustPayDateToPreviousWorkday(LocalDate payDate, Set<LocalDate> holidays) {
        LocalDate cur = payDate;
        for (int i = 0; i < 10; i++) {
            DayOfWeek dow = cur.getDayOfWeek();
            boolean weekend = dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
            if (!weekend && (holidays == null || !holidays.contains(cur))) {
                return cur;
            }
            cur = cur.minusDays(1);
        }
        return cur;
    }

    private static void requirePayrollOfficer(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> Set.of("PAYROLL_OFFICER", "SYSTEM_ADMIN").contains(r))) {
            throw new AccessDeniedException("Hanya Payroll Officer atau System Admin yang dapat menjalankan aksi payroll ini.");
        }
    }

    private static void requirePayrollRead(HrisSessionPrincipal actor) {
        if (actor == null || actor.roles().stream().noneMatch(r -> Set.of("PAYROLL_OFFICER", "SYSTEM_ADMIN", "AUDITOR").contains(r))) {
            throw new AccessDeniedException("Akses modul payroll ditolak.");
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
