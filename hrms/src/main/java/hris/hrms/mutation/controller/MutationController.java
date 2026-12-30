package hris.hrms.mutation.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.mutation.domain.MutationModels.MutationRequestRow;
import hris.hrms.mutation.dto.MutationDtos.CancelMutationRequest;
import hris.hrms.mutation.dto.MutationDtos.CreateMutationRequest;
import hris.hrms.mutation.service.MutationService;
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

@RestController
@RequestMapping("/api/v1/mutations")
public class MutationController {

    private final MutationService mutationService;

    public MutationController(MutationService mutationService) {
        this.mutationService = Objects.requireNonNull(mutationService);
    }

    @PostMapping
    public ResponseEntity<MutationRequestRow> create(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateMutationRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mutationService.create(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping
    public List<MutationRequestRow> list(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long employmentId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return mutationService.list(actor, employmentId, status, page, size);
    }

    @PostMapping("/{id}/approve")
    public MutationRequestRow approve(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest http
    ) {
        return mutationService.approvePending(actor, id, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/{id}/cancel")
    public MutationRequestRow cancel(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CancelMutationRequest request,
            HttpServletRequest http
    ) {
        return mutationService.cancel(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }
}
