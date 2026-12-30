package hris.hrms.payroll.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.payroll.domain.PayrollModels.*;
import hris.hrms.payroll.dto.PayrollDtos.*;
import hris.hrms.payroll.service.PayrollService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payroll")
public class PayrollController {

    private final PayrollService payrollService;

    public PayrollController(PayrollService payrollService) {
        this.payrollService = Objects.requireNonNull(payrollService);
    }

    @PostMapping("/periods")
    public ResponseEntity<PayrollPeriodRow> createPeriod(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreatePayrollPeriodRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(payrollService.createPeriod(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/periods")
    public List<PayrollPeriodRow> listPeriods(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return payrollService.listPeriods(actor, companyId, page, size);
    }

    @PostMapping("/runs")
    public ResponseEntity<PayrollRunRow> createRun(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreatePayrollRunRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(payrollService.createRun(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/runs")
    public List<PayrollRunRow> listRuns(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Long periodId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return payrollService.listRuns(actor, companyId, periodId, page, size);
    }

    @GetMapping("/runs/{runId}")
    public PayrollRunDetailResponse getRunDetail(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId
    ) {
        return payrollService.getRunDetail(actor, runId);
    }

    @PostMapping("/runs/{runId}/calculate")
    public PayrollRunDetailResponse calculateRun(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody(required = false) CalculatePayrollRequest request,
            HttpServletRequest http
    ) {
        return payrollService.calculateRun(actor, runId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/runs/{runId}/lock")
    public PayrollRunRow lockRun(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody(required = false) LockPayrollRequest request,
            HttpServletRequest http
    ) {
        return payrollService.lockRun(actor, runId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/runs/{runId}/reopen")
    public PayrollRunRow reopenRun(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody ReopenPayrollRequest request,
            HttpServletRequest http
    ) {
        return payrollService.reopenRun(actor, runId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/runs/{runId}/mark-paid")
    public PayrollRunRow markPaid(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest http
    ) {
        return payrollService.markPaid(actor, runId, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/runs/{runId}/publish")
    public PayrollRunRow publishPayslips(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest http
    ) {
        return payrollService.publishPayslips(actor, runId, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/runs/{runId}/cancel")
    public PayrollRunRow cancelRun(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CancelPayrollRunRequest request,
            HttpServletRequest http
    ) {
        return payrollService.cancelRun(actor, runId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/adjustments")
    public ResponseEntity<PayrollAdjustmentRow> createAdjustment(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateAdjustmentRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(payrollService.createAdjustment(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PostMapping("/runs/{runId}/export-batch-pdf")
    public Map<String, String> exportBatchPdf(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId,
            HttpServletRequest http
    ) {
        String storageKey = payrollService.exportBatchPdfToRustFs(actor, runId, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return Map.of("storageKey", storageKey);
    }

    @GetMapping("/runs/{runId}/tax-recap")
    public List<TaxOfficeRecapRow> exportTaxRecap(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId,
            HttpServletRequest http
    ) {
        return payrollService.exportTaxOfficeRecap(actor, runId, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @GetMapping(value = "/runs/{runId}/bank-csv", produces = "text/csv")
    public ResponseEntity<String> exportBankCsv(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long runId,
            HttpServletRequest http
    ) {
        String csv = payrollService.exportBankCsv(actor, runId, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"bank-payroll-" + runId + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv);
    }
}
