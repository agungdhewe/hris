package hris.hrms.dashboard.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.dashboard.dto.DashboardDtos.DashboardManifestResponse;
import hris.hrms.dashboard.dto.DashboardDtos.DashboardWidgetDataResponse;
import hris.hrms.dashboard.service.DashboardService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * Endpoint Dashboard berbasis role dengan dukungan lazy loading per widget,
 * validasi whitelist widgetKey, scoping company anti-IDOR, dan RLS aktif.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = Objects.requireNonNull(dashboardService);
    }

    @GetMapping
    public DashboardManifestResponse getManifest(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId
    ) {
        return dashboardService.getManifest(actor, companyId);
    }

    @GetMapping("/widgets/{widgetKey}")
    public DashboardWidgetDataResponse getWidget(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable String widgetKey,
            @RequestParam(required = false) Long companyId
    ) {
        return dashboardService.getWidgetData(actor, widgetKey, companyId);
    }
}
