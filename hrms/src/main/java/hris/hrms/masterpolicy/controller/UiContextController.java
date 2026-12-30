package hris.hrms.masterpolicy.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UiContextResponse;
import hris.hrms.masterpolicy.service.UiContextService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * Menyediakan konteks sesi ringan untuk UI adaptif (judul/versi, profil ringkas, company scoping, & module toggle).
 */
@RestController
@RequestMapping("/api/v1/ui")
public class UiContextController {

    private final UiContextService uiContextService;

    public UiContextController(UiContextService uiContextService) {
        this.uiContextService = Objects.requireNonNull(uiContextService);
    }

    @GetMapping("/context")
    public UiContextResponse getUiContext(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId
    ) {
        return uiContextService.getUiContext(actor, companyId);
    }
}
