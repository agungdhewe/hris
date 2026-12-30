package hris.hrms.dashboard.service;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.dashboard.dto.DashboardDtos.DashboardWidgetDataResponse;
import hris.hrms.dashboard.dto.DashboardDtos.WidgetPriority;

import java.util.Map;
import java.util.Set;

/**
 * Strategy interface per widget dashboard untuk mendukung lazy loading ({@code HIGH} vs {@code LAZY})
 * dan isolasi ketat hak akses per role.
 */
public interface DashboardWidgetProvider {

    String widgetKey();

    String title();

    Set<String> allowedRoles();

    String requiredModule();

    WidgetPriority priority();

    int displayOrder();

    DashboardWidgetDataResponse fetch(
            HrisSessionPrincipal actor,
            String resolvedRole,
            Long activeCompanyId,
            Map<String, Boolean> enabledModules
    );
}
