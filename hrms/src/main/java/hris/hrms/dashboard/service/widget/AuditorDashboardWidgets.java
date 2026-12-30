package hris.hrms.dashboard.service.widget;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.dashboard.dto.DashboardDtos.*;
import hris.hrms.dashboard.repository.DashboardRepository;
import hris.hrms.dashboard.service.DashboardWidgetProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Configuration
public class AuditorDashboardWidgets {

    private static final Set<String> AUDITOR_ROLES = Set.of("AUDITOR");

    @Bean
    public DashboardWidgetProvider auditorEvents7dWidget(DashboardRepository repository, Clock clock) {
        return new Widget(
                "auditor_events_7d", "Event Audit (7 Hari)", AUDITOR_ROLES, "audit-versioning", WidgetPriority.HIGH, 10,
                (actor, role, companyId, modules) -> {
                    long total = repository.countAuditEventsSince(actor.tenantId(), companyId, Instant.now(clock).minus(7, ChronoUnit.DAYS));
                    return DashboardWidgetDataResponse.cards("auditor_events_7d", role, companyId, List.of(
                            new SummaryCard("audit_7d", "Event Audit (7 Hari)", String.valueOf(total), "info", "Tercatat append-only")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider auditorSensitive7dWidget(DashboardRepository repository, Clock clock) {
        return new Widget(
                "auditor_sensitive_7d", "Aksi Sensitif (7 Hari)", AUDITOR_ROLES, "audit-versioning", WidgetPriority.HIGH, 20,
                (actor, role, companyId, modules) -> {
                    long sensitive = repository.countSensitiveAuditEventsSince(actor.tenantId(), companyId, Instant.now(clock).minus(7, ChronoUnit.DAYS));
                    return DashboardWidgetDataResponse.cards("auditor_sensitive_7d", role, companyId, List.of(
                            new SummaryCard("audit_sensitive_7d", "Aksi Sensitif (7 Hari)", String.valueOf(sensitive),
                                    sensitive > 0 ? "warning" : "neutral", "UNMASK / EXPORT / OVERRIDE / REOPEN")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider auditorRecentLogsWidget(DashboardRepository repository) {
        return new Widget(
                "auditor_recent_logs", "Log Audit Terbaru", AUDITOR_ROLES, "audit-versioning", WidgetPriority.LAZY, 30,
                (actor, role, companyId, modules) -> DashboardWidgetDataResponse.highlights(
                        "auditor_recent_logs", role, companyId, repository.findRecentAuditHighlights(actor.tenantId(), companyId))
        );
    }

    @FunctionalInterface
    interface FetchFn {
        DashboardWidgetDataResponse fetch(HrisSessionPrincipal actor, String role, Long companyId, Map<String, Boolean> modules);
    }

    private record Widget(
            String widgetKey, String title, Set<String> allowedRoles, String requiredModule,
            WidgetPriority priority, int displayOrder, FetchFn fn
    ) implements DashboardWidgetProvider {
        @Override
        public DashboardWidgetDataResponse fetch(HrisSessionPrincipal actor, String resolvedRole, Long activeCompanyId, Map<String, Boolean> enabledModules) {
            return fn.fetch(actor, resolvedRole, activeCompanyId, enabledModules);
        }
    }
}
