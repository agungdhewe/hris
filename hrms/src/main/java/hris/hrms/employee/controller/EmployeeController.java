package hris.hrms.employee.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.employee.dto.EmployeeDtos.*;
import hris.hrms.employee.service.EmployeeService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Controller REST manajemen karyawan 3 lapis ({@code person} -> {@code employment} -> {@code assignment}).
 */
@RestController
@RequestMapping("/api/v1/employees")
public class EmployeeController {

    private final EmployeeService employeeService;

    public EmployeeController(EmployeeService employeeService) {
        this.employeeService = Objects.requireNonNull(employeeService);
    }

    @PostMapping
    public ResponseEntity<EmployeeDetailResponse> createEmployee(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateEmployeeRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(employeeService.createEmployee(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping
    public List<EmployeeGridItem> listEmployees(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long employerCompanyId,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return employeeService.listEmployees(actor, employerCompanyId, sortBy, sortDir, page, size);
    }

    @GetMapping("/supervisor-view")
    public List<ClientSupervisorEmployeeItem> listForClientSupervisor(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return employeeService.listForClientSupervisor(actor, page, size);
    }

    @GetMapping("/{employmentId}")
    public EmployeeDetailResponse getDetail(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId
    ) {
        return employeeService.getEmployeeDetail(actor, employmentId);
    }

    @PostMapping("/{employmentId}/bank-accounts")
    public ResponseEntity<BankAccountMaskedDto> addBankAccount(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody AddBankAccountRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(employeeService.addBankAccount(actor, employmentId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PutMapping("/{employmentId}/tax")
    public ResponseEntity<Void> updateTax(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpdateEmploymentTaxRequest request,
            HttpServletRequest http
    ) {
        employeeService.updateEmploymentTax(actor, employmentId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{employmentId}/assignments")
    public ResponseEntity<Void> createAssignment(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateAssignmentRequest request,
            HttpServletRequest http
    ) {
        employeeService.createAssignment(actor, employmentId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/{employmentId}/bench")
    public ResponseEntity<Void> setBench(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestParam LocalDate effectiveDate,
            HttpServletRequest http
    ) {
        employeeService.setBenchStatus(actor, employmentId, effectiveDate, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{employmentId}/terminate")
    public ResponseEntity<Void> terminate(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody TerminateEmploymentRequest request,
            HttpServletRequest http
    ) {
        employeeService.terminateEmployment(actor, employmentId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{employmentId}/unmask")
    public UnmaskPiiResponse unmaskPii(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @RequestParam String field,
            HttpServletRequest http
    ) {
        return employeeService.unmaskPii(actor, employmentId, field, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @GetMapping("/export/csv")
    public ResponseEntity<String> exportCsv(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long employerCompanyId,
            HttpServletRequest http
    ) {
        String csv = employeeService.exportEmployeesCsv(actor, employerCompanyId, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"employees.csv\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csv);
    }

    @GetMapping("/{employmentId}/allowed-sites")
    public List<AllowedSiteRow> listAllowedSites(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId
    ) {
        return employeeService.listAllowedSites(actor, employmentId);
    }

    @PostMapping("/{employmentId}/allowed-sites")
    public ResponseEntity<AllowedSiteRow> addAllowedSite(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpsertAllowedSiteRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(employeeService.addAllowedSite(actor, employmentId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PostMapping("/{employmentId}/allowed-sites/{allowedSiteId}/deactivate")
    public ResponseEntity<Void> deactivateAllowedSite(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @PathVariable("allowedSiteId") long allowedSiteId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeactivateAllowedRelationRequest request,
            HttpServletRequest http
    ) {
        employeeService.deactivateAllowedSite(actor, employmentId, allowedSiteId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{employmentId}/allowed-companies")
    public List<AllowedCompanyRow> listAllowedCompanies(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId
    ) {
        return employeeService.listAllowedCompanies(actor, employmentId);
    }

    @PostMapping("/{employmentId}/allowed-companies")
    public ResponseEntity<AllowedCompanyRow> addAllowedCompany(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpsertAllowedCompanyRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(employeeService.addAllowedCompany(actor, employmentId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PostMapping("/{employmentId}/allowed-companies/{allowedCompanyId}/deactivate")
    public ResponseEntity<Void> deactivateAllowedCompany(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("employmentId") long employmentId,
            @PathVariable("allowedCompanyId") long allowedCompanyId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeactivateAllowedRelationRequest request,
            HttpServletRequest http
    ) {
        employeeService.deactivateAllowedCompany(actor, employmentId, allowedCompanyId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }
}
