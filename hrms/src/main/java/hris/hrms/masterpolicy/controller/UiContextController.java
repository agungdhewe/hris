package hris.hrms.masterpolicy.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UiContextResponse;
import hris.hrms.masterpolicy.service.MasterPolicyService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * Menyediakan konteks sesi ringan untuk UI adaptif (jumlah company/site & module toggle aktif).
 */
@RestController
@RequestMapping("/api/v1/ui")
public class UiContextController {

    private final MasterPolicyService policyService;

    public UiContextController(MasterPolicyService policyService) {
        this.policyService = Objects.requireNonNull(policyService);
    }

    @GetMapping("/context")
    public UiContextResponse getUiContext(@AuthenticationPrincipal HrisSessionPrincipal actor) {
        return policyService.getUiContext(actor);
    }
}
