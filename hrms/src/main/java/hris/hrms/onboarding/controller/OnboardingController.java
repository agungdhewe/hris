package hris.hrms.onboarding.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingCaseRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTaskRow;
import hris.hrms.onboarding.domain.OnboardingModels.OnboardingTemplateRow;
import hris.hrms.onboarding.dto.OnboardingDtos.*;
import hris.hrms.onboarding.service.OnboardingService;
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
@RequestMapping("/api/v1/onboarding")
public class OnboardingController {

    private final OnboardingService onboardingService;

    public OnboardingController(OnboardingService onboardingService) {
        this.onboardingService = Objects.requireNonNull(onboardingService);
    }

    @PostMapping("/templates")
    public ResponseEntity<OnboardingTemplateRow> createTemplate(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateTemplateRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(onboardingService.createTemplate(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/templates")
    public List<OnboardingTemplateRow> listTemplates(@AuthenticationPrincipal HrisSessionPrincipal actor) {
        return onboardingService.listTemplates(actor);
    }

    @PostMapping("/cases")
    public ResponseEntity<OnboardingCaseDetailResponse> createCase(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateOnboardingCaseRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(onboardingService.createCase(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/cases")
    public List<OnboardingCaseRow> listCases(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return onboardingService.listCases(actor, companyId, status, page, size);
    }

    @GetMapping("/cases/{caseId}")
    public OnboardingCaseDetailResponse getCase(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long caseId
    ) {
        return onboardingService.getCase(actor, caseId);
    }

    @PatchMapping("/cases/{caseId}/tasks/{taskId}")
    public OnboardingTaskRow updateTask(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long caseId,
            @PathVariable long taskId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpdateOnboardingTaskRequest request,
            HttpServletRequest http
    ) {
        return onboardingService.updateTask(actor, caseId, taskId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/cases/{caseId}/complete")
    public OnboardingCaseRow completeCase(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long caseId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest http
    ) {
        return onboardingService.completeCase(actor, caseId, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/cases/{caseId}/cancel")
    public OnboardingCaseRow cancelCase(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long caseId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CancelOnboardingRequest request,
            HttpServletRequest http
    ) {
        return onboardingService.cancelCase(actor, caseId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }
}
