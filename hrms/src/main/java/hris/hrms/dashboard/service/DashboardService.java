package hris.hrms.dashboard.service;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.dashboard.dto.DashboardDtos.DashboardManifestResponse;
import hris.hrms.dashboard.dto.DashboardDtos.DashboardWidgetDataResponse;
import hris.hrms.dashboard.dto.DashboardDtos.DashboardWidgetMeta;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UiContextResponse;
import hris.hrms.masterpolicy.service.UiContextService;
import hris.hrms.tenancy.TenantRlsService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Layanan dashboard berbasis Strategy Pattern per widget ({@link DashboardWidgetProvider})
 * dengan manifest ringan untuk lazy loading ({@code HIGH} vs {@code LAZY}), validasi whitelist widget,
 * anti-IDOR company scoping, dan RLS {@code app.tenant_id}.
 */
@Service
public class DashboardService {

    private static final List<String> ROLE_PRIORITY = List.of(
            "SYSTEM_ADMIN",
            "HR_ADMIN",
            "PAYROLL_OFFICER",
            "AUDITOR",
            "MANAGER",
            "UNIT_PIC",
            "CLIENT_SUPERVISOR",
            "EMPLOYEE"
    );

    private final List<DashboardWidgetProvider> widgets;
    private final Map<String, DashboardWidgetProvider> widgetByKey;
    private final UiContextService uiContextService;
    private final TenantRlsService tenantRlsService;

    public DashboardService(
            List<DashboardWidgetProvider> widgets,
            UiContextService uiContextService,
            TenantRlsService tenantRlsService
    ) {
        this.widgets = Objects.requireNonNull(widgets).stream()
                .sorted(Comparator.comparingInt(DashboardWidgetProvider::displayOrder))
                .toList();
        this.widgetByKey = this.widgets.stream()
                .collect(Collectors.toUnmodifiableMap(DashboardWidgetProvider::widgetKey, Function.identity()));
        this.uiContextService = Objects.requireNonNull(uiContextService);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
    }

    public DashboardManifestResponse getManifest(HrisSessionPrincipal actor, Long requestedCompanyId) {
        UiContextResponse uiCtx = uiContextService.getUiContext(actor, requestedCompanyId);
        Long activeCompanyId = uiCtx.activeCompanyId();
        Map<String, Boolean> enabledModules = uiCtx.enabledModules();
        String selectedRole = resolveHighestPriorityRole(actor.roles());

        List<DashboardWidgetMeta> metas = widgets.stream()
                .filter(w -> w.allowedRoles().contains(selectedRole))
                .filter(w -> isModuleEnabled(enabledModules, w.requiredModule()))
                .map(w -> new DashboardWidgetMeta(w.widgetKey(), w.title(), w.priority(), w.requiredModule()))
                .toList();

        return new DashboardManifestResponse(selectedRole, activeCompanyId, metas);
    }

    public DashboardWidgetDataResponse getWidgetData(HrisSessionPrincipal actor, String widgetKey, Long requestedCompanyId) {
        UiContextResponse uiCtx = uiContextService.getUiContext(actor, requestedCompanyId);
        Long activeCompanyId = uiCtx.activeCompanyId();
        Map<String, Boolean> enabledModules = uiCtx.enabledModules();
        String selectedRole = resolveHighestPriorityRole(actor.roles());

        DashboardWidgetProvider widget = widgetByKey.get(widgetKey);
        if (widget == null) {
            throw new ResourceNotFoundException("Widget dashboard tidak ditemukan: " + widgetKey);
        }
        if (!widget.allowedRoles().contains(selectedRole) || !isModuleEnabled(enabledModules, widget.requiredModule())) {
            throw new AccessDeniedException("Anda tidak memiliki akses ke widget dashboard: " + widgetKey);
        }

        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> widget.fetch(actor, selectedRole, activeCompanyId, enabledModules)
        );
    }

    static String resolveHighestPriorityRole(List<String> actorRoles) {
        if (actorRoles != null) {
            for (String candidate : ROLE_PRIORITY) {
                if (actorRoles.contains(candidate)) {
                    return candidate;
                }
            }
        }
        return "EMPLOYEE";
    }

    private static boolean isModuleEnabled(Map<String, Boolean> modules, String requiredModule) {
        if (requiredModule == null || requiredModule.isBlank() || modules == null) {
            return true;
        }
        return !Boolean.FALSE.equals(modules.get(requiredModule));
    }
}
