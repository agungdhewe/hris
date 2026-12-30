package hris.hrms.auth.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.dto.CreateInviteRequest;
import hris.hrms.auth.dto.InviteSummaryResponse;
import hris.hrms.auth.service.UserInvitationService;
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
import java.util.Objects;
import java.util.UUID;

/**
 * API Admin untuk manajemen undangan user ({@code SYSTEM_ADMIN} & {@code HR_ADMIN}).
 */
@RestController
@RequestMapping("/api/v1/admin/invitations")
public class UserInvitationController {

    private final UserInvitationService invitationService;

    public UserInvitationController(UserInvitationService invitationService) {
        this.invitationService = Objects.requireNonNull(invitationService);
    }

    @PostMapping
    public ResponseEntity<InviteSummaryResponse> createInvite(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateInviteRequest request,
            HttpServletRequest httpRequest
    ) {
        InviteSummaryResponse created = invitationService.createInvite(
                actor, request, idempotencyKey,
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent")
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public List<InviteSummaryResponse> listInvitations(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return invitationService.listInvitations(actor, page, size);
    }

    @PostMapping("/{id}/resend")
    public InviteSummaryResponse resendInvite(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long invitationId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest httpRequest
    ) {
        return invitationService.resendInvite(
                actor, invitationId, idempotencyKey,
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent")
        );
    }

    @PostMapping("/{id}/revoke")
    public ResponseEntity<Void> revokeInvite(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long invitationId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest httpRequest
    ) {
        invitationService.revokeInvite(
                actor, invitationId, idempotencyKey,
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent")
        );
        return ResponseEntity.noContent().build();
    }
}
