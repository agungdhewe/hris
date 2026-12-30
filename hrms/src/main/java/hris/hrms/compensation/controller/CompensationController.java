package hris.hrms.compensation.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.compensation.domain.CompensationModels.CompensationAssignmentRow;
import hris.hrms.compensation.domain.CompensationModels.PayrollComponentRow;
import hris.hrms.compensation.dto.CompensationDtos.*;
import hris.hrms.compensation.service.CompensationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/compensation")
public class CompensationController {

    private final CompensationService compensationService;

    public CompensationController(CompensationService compensationService) {
        this.compensationService = Objects.requireNonNull(compensationService);
    }

    @PostMapping("/components")
    public ResponseEntity<PayrollComponentRow> createComponent(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreatePayrollComponentRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(compensationService.createComponent(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/components")
    public List<PayrollComponentRow> listComponents(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(defaultValue = "true") boolean activeOnly
    ) {
        return compensationService.listComponents(actor, companyId, activeOnly);
    }

    @PostMapping("/components/{componentId}/deactivate")
    public ResponseEntity<Void> deactivateComponent(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long componentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest http
    ) {
        compensationService.deactivateComponent(actor, componentId, false, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/components/{componentId}")
    public ResponseEntity<Void> deleteComponent(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long componentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest http
    ) {
        compensationService.deactivateComponent(actor, componentId, true, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/assignments")
    public ResponseEntity<CompensationAssignmentRow> assignCompensation(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateCompensationAssignmentRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(compensationService.assignCompensation(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/assignments")
    public List<CompensationAssignmentRow> listAssignments(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long employmentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return compensationService.listAssignments(actor, employmentId, page, size);
    }

    @PostMapping("/imports/preview")
    public VariableImportPreviewResponse previewImport(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @Valid @RequestBody VariableImportBatchRequest request
    ) {
        return compensationService.previewVariableImport(actor, request);
    }

    @PostMapping("/imports/commit")
    public ResponseEntity<List<CompensationAssignmentRow>> commitImport(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody VariableImportBatchRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(compensationService.commitVariableImport(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @DeleteMapping("/assignments/{assignmentId}")
    public ResponseEntity<Void> deleteFutureAssignment(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long assignmentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestParam String reason,
            HttpServletRequest http
    ) {
        compensationService.deleteFutureAssignment(actor, assignmentId, reason, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }
}
