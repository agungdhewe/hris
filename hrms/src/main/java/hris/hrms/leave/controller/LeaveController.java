package hris.hrms.leave.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.leave.domain.LeaveModels.LeaveBalanceRow;
import hris.hrms.leave.domain.LeaveModels.LeaveRequestRow;
import hris.hrms.leave.domain.LeaveModels.LeaveTypeRow;
import hris.hrms.leave.dto.LeaveDtos.*;
import hris.hrms.leave.service.LeaveService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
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
@RequestMapping("/api/v1/leaves")
public class LeaveController {

    private final LeaveService leaveService;

    public LeaveController(LeaveService leaveService) {
        this.leaveService = Objects.requireNonNull(leaveService);
    }

    @PostMapping("/types")
    public ResponseEntity<LeaveTypeRow> createLeaveType(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateLeaveTypeRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(leaveService.createLeaveType(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/types")
    public List<LeaveTypeRow> listLeaveTypes(@AuthenticationPrincipal HrisSessionPrincipal actor) {
        return leaveService.listLeaveTypes(actor);
    }

    @PostMapping("/balances/grant")
    public LeaveBalanceRow grantBalance(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody GrantLeaveBalanceRequest request,
            HttpServletRequest http
    ) {
        return leaveService.grantOrAccrueBalance(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping
    public ResponseEntity<LeaveRequestRow> submitLeave(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody SubmitLeaveRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(leaveService.submitLeaveRequest(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping
    public List<LeaveRequestRow> listRequests(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return leaveService.listRequests(actor, page, size);
    }

    @PostMapping("/{id}/approval")
    public LeaveRequestRow processApproval(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody ApprovalActionRequest request,
            HttpServletRequest http
    ) {
        return leaveService.processApproval(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/{id}/resubmit")
    public LeaveRequestRow resubmit(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody ResubmitLeaveRequest request,
            HttpServletRequest http
    ) {
        return leaveService.resubmitRevisedRequest(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<Void> cancelApproved(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CancelLeaveRequest request,
            HttpServletRequest http
    ) {
        leaveService.cancelApprovedLeave(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/delegations")
    public ResponseEntity<Map<String, Long>> createDelegation(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateDelegationRequest request,
            HttpServletRequest http
    ) {
        long id = leaveService.createDelegation(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", id));
    }
}
