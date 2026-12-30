package hris.hrms.dashboard.service.widget;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.dashboard.dto.DashboardDtos.*;
import hris.hrms.dashboard.repository.DashboardRepository;
import hris.hrms.dashboard.service.DashboardWidgetProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Configuration
public class PayrollDashboardWidgets {

    private static final Set<String> PAYROLL_ROLES = Set.of("PAYROLL_OFFICER");

    @Bean
    public DashboardWidgetProvider payrollPeriodStatusWidget(DashboardRepository repository) {
        return new Widget(
                "payroll_period_status", "Status Periode Payroll", PAYROLL_ROLES, "payroll", WidgetPriority.HIGH, 10,
                (actor, role, companyId, modules) -> {
                    String summary = repository.findLatestPayrollPeriodSummary(actor.tenantId(), companyId)
                            .orElse("Belum ada periode");
                    return DashboardWidgetDataResponse.cards("payroll_period_status", role, companyId, List.of(
                            new SummaryCard("payroll_period", "Periode Payroll Terakhir", summary, "info", "Status periode")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider payrollRunsSummaryWidget(DashboardRepository repository) {
        return new Widget(
                "payroll_runs_summary", "Ringkasan Payroll Run", PAYROLL_ROLES, "payroll", WidgetPriority.HIGH, 20,
                (actor, role, companyId, modules) -> {
                    Map<String, Long> byStatus = repository.countPayrollRunsByStatus(actor.tenantId(), companyId);
                    long draftOrCalc = byStatus.getOrDefault("DRAFT", 0L) + byStatus.getOrDefault("CALCULATED", 0L);
                    long locked = byStatus.getOrDefault("LOCKED", 0L);
                    long published = repository.countPublishedPayrollRuns(actor.tenantId(), companyId);
                    return DashboardWidgetDataResponse.cards("payroll_runs_summary", role, companyId, List.of(
                            new SummaryCard("runs_draft_calc", "Run Draft / Calculated", String.valueOf(draftOrCalc),
                                    "neutral", "Locked: " + locked),
                            new SummaryCard("runs_published", "Run Slip Terbit", String.valueOf(published), "success", "Sudah PUBLISH")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider payrollPayGroupEmployeesWidget(DashboardRepository repository) {
        return new Widget(
                "payroll_paygroup_employees", "Karyawan Pay Group Aktif", PAYROLL_ROLES, "payroll", WidgetPriority.HIGH, 30,
                (actor, role, companyId, modules) -> {
                    long count = repository.countActiveEmployeesInPayGroups(actor.tenantId(), companyId);
                    return DashboardWidgetDataResponse.cards("payroll_paygroup_employees", role, companyId, List.of(
                            new SummaryCard("paygroup_employees", "Karyawan Pay Group Aktif", String.valueOf(count), "info", "Siap proses payroll")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider payrollRecentRunsWidget(DashboardRepository repository) {
        return new Widget(
                "payroll_recent_runs", "Payroll Run Terbaru", PAYROLL_ROLES, "payroll", WidgetPriority.LAZY, 40,
                (actor, role, companyId, modules) -> DashboardWidgetDataResponse.highlights(
                        "payroll_recent_runs", role, companyId, repository.findRecentPayrollRuns(actor.tenantId(), companyId))
        );
    }

    @Bean
    public DashboardWidgetProvider payrollQuickLinksWidget() {
        return new Widget(
                "payroll_quick_links", "Akses Cepat Payroll", PAYROLL_ROLES, "payroll", WidgetPriority.LAZY, 50,
                (actor, role, companyId, modules) -> {
                    List<QuickLink> links = new ArrayList<>();
                    links.add(new QuickLink("Penggajian & PPh 21", "payroll"));
                    if (modules == null || !Boolean.FALSE.equals(modules.get("compensation-benefit"))) {
                        links.add(new QuickLink("Kompensasi & Benefit", "compensation"));
                    }
                    return DashboardWidgetDataResponse.quickLinks("payroll_quick_links", role, companyId, links);
                }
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
