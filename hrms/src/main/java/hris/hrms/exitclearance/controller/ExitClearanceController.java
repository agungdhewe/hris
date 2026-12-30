package hris.hrms.exitclearance.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.exitclearance.domain.ExitClearanceModels.ExitCaseRow;
import hris.hrms.exitclearance.domain.ExitClearanceModels.ExitClearanceItemRow;
import hris.hrms.exitclearance.dto.ExitClearanceDtos.*;
import hris.hrms.exitclearance.service.ExitClearanceService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
@RequestMapping("/api/v1/exit-cases")
public class ExitClearanceController {

    private final ExitClearanceService exitClearanceService;

    public ExitClearanceController(ExitClearanceService exitClearanceService) {
        this.exitClearanceService = Objects.requireNonNull(exitClearanceService);
    }

    @PostMapping
    public ResponseEntity<ExitCaseDetailResponse> createCase(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateExitCaseRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(exitClearanceService.createExitCase(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping
    public List<ExitCaseRow> listCases(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return exitClearanceService.listCases(actor, companyId, status, page, size);
    }

    @GetMapping("/{caseId}")
    public ExitCaseDetailResponse getCase(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long caseId
    ) {
        return exitClearanceService.getCase(actor, caseId);
    }

    @PatchMapping("/{caseId}/items/{itemId}")
    public ExitClearanceItemRow updateItem(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long caseId,
            @PathVariable long itemId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpdateClearanceItemRequest request,
            HttpServletRequest http
    ) {
        return exitClearanceService.updateItem(actor, caseId, itemId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/{caseId}/close")
    public ExitCaseRow closeCase(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long caseId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody(required = false) CloseExitCaseRequest request,
            HttpServletRequest http
    ) {
        return exitClearanceService.closeCase(actor, caseId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/{caseId}/withdraw")
    public ExitCaseRow withdrawResign(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long caseId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CancelExitCaseRequest request,
            HttpServletRequest http
    ) {
        return exitClearanceService.withdrawResign(actor, caseId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }
}
