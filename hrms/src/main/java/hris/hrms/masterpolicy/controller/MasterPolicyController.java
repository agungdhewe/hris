package hris.hrms.masterpolicy.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.masterpolicy.domain.MasterPolicyModels.*;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.*;
import hris.hrms.masterpolicy.service.MasterPolicyService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * Controller REST untuk {@code module_toggle}, {@code holiday_calendar}, {@code pay_group},
 * {@code policy_setting}, {@code disciplinary_level_policy}, {@code exit_clearance_template}, dan {@code announcement}.
 */
@RestController
@RequestMapping("/api/v1/master")
public class MasterPolicyController {

    private final MasterPolicyService policyService;

    public MasterPolicyController(MasterPolicyService policyService) {
        this.policyService = Objects.requireNonNull(policyService);
    }

    @GetMapping("/module-toggles")
    public List<ModuleToggleRow> listModuleToggles(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId
    ) {
        return policyService.listModuleToggles(actor, companyId);
    }

    @PutMapping("/module-toggles")
    public ResponseEntity<Void> upsertModuleToggle(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpsertModuleToggleRequest request,
            HttpServletRequest http
    ) {
        policyService.upsertModuleToggle(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/holidays")
    public List<HolidayRow> listHolidays(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        return policyService.listHolidays(actor, page, size);
    }

    @PostMapping("/holidays")
    public ResponseEntity<HolidayRow> createHoliday(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateHolidayRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(policyService.createHoliday(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @DeleteMapping("/holidays/{id}")
    public ResponseEntity<Void> softDeleteHoliday(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeactivateRequest request,
            HttpServletRequest http
    ) {
        policyService.softDeleteHoliday(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/pay-groups")
    public List<PayGroupRow> listPayGroups(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return policyService.listPayGroups(actor, sortBy, sortDir, page, size);
    }

    @PostMapping("/pay-groups")
    public ResponseEntity<PayGroupRow> createPayGroup(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreatePayGroupRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(policyService.createPayGroup(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PostMapping("/policies")
    public ResponseEntity<PolicySettingRow> upsertPolicySetting(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpsertPolicySettingRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(policyService.upsertPolicySetting(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PutMapping("/policies/{id}")
    public PolicySettingRow updatePolicySetting(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpsertPolicySettingRequest request,
            HttpServletRequest http
    ) {
        return policyService.updatePolicySettingWithVersion(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @GetMapping("/policies/effective")
    public PolicySettingRow resolveEffectivePolicy(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Long siteId,
            @RequestParam(required = false) Long payGroupId,
            @RequestParam String policyKey,
            @RequestParam(required = false) LocalDate asOfDate
    ) {
        return policyService.resolveEffectivePolicy(actor, companyId, siteId, payGroupId, policyKey, asOfDate);
    }

    @GetMapping("/disciplinary-policies")
    public List<DisciplinaryLevelPolicyRow> listDisciplinaryPolicies(
            @AuthenticationPrincipal HrisSessionPrincipal actor
    ) {
        return policyService.listDisciplinaryPolicies(actor);
    }

    @PutMapping("/disciplinary-policies")
    public DisciplinaryLevelPolicyRow upsertDisciplinaryPolicy(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpsertDisciplinaryLevelPolicyRequest request,
            HttpServletRequest http
    ) {
        return policyService.upsertDisciplinaryPolicy(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @GetMapping("/exit-clearance-templates")
    public List<ExitClearanceTemplateRow> listExitClearanceTemplates(
            @AuthenticationPrincipal HrisSessionPrincipal actor
    ) {
        return policyService.listExitClearanceTemplates(actor);
    }

    @PostMapping("/exit-clearance-templates")
    public ResponseEntity<ExitClearanceTemplateRow> createExitClearanceTemplate(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateExitClearanceTemplateRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(policyService.createExitClearanceTemplate(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/announcements")
    public List<AnnouncementRow> listAnnouncements(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return policyService.listAnnouncements(actor, page, size);
    }

    @PostMapping("/announcements")
    public ResponseEntity<AnnouncementRow> createAnnouncement(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateAnnouncementRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(policyService.createAnnouncement(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }
}
