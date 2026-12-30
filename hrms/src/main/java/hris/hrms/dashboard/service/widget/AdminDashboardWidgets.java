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
public class AdminDashboardWidgets {

    private static final Set<String> ADMIN_ROLES = Set.of("SYSTEM_ADMIN", "HR_ADMIN");

    @Bean
    public DashboardWidgetProvider adminEmployeesSummaryWidget(DashboardRepository repository) {
        return new Widget(
                "admin_employees_summary", "Ringkasan Karyawan", ADMIN_ROLES, "employee", WidgetPriority.HIGH, 10,
                (actor, role, companyId, modules) -> {
                    Map<String, Long> byStatus = repository.countEmploymentsByStatus(actor.tenantId(), companyId);
                    long active = byStatus.getOrDefault("ACTIVE", 0L);
                    long bench = byStatus.getOrDefault("BENCH", 0L);
                    long exited = byStatus.getOrDefault("RESIGNED", 0L) + byStatus.getOrDefault("TERMINATED", 0L);
                    return DashboardWidgetDataResponse.cards("admin_employees_summary", role, companyId, List.of(
                            new SummaryCard("employees_active", "Karyawan Aktif", String.valueOf(active), "success",
                                    "Bench: " + bench + " • Exit: " + exited)
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider adminLeavesSummaryWidget(DashboardRepository repository) {
        return new Widget(
                "admin_leaves_summary", "Cuti Pending & Overdue", ADMIN_ROLES, "leave", WidgetPriority.HIGH, 20,
                (actor, role, companyId, modules) -> {
                    long pending = repository.countPendingOrOverdueLeaves(actor.tenantId(), companyId);
                    return DashboardWidgetDataResponse.cards("admin_leaves_summary", role, companyId, List.of(
                            new SummaryCard("leaves_pending", "Cuti Pending / Overdue", String.valueOf(pending),
                                    pending > 0 ? "warning" : "neutral", "Menunggu persetujuan")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider adminOnboardingSummaryWidget(DashboardRepository repository) {
        return new Widget(
                "admin_onboarding_summary", "Onboarding Aktif", ADMIN_ROLES, "onboarding", WidgetPriority.HIGH, 30,
                (actor, role, companyId, modules) -> {
                    long count = repository.countActiveOnboardingCases(actor.tenantId(), companyId);
                    return DashboardWidgetDataResponse.cards("admin_onboarding_summary", role, companyId, List.of(
                            new SummaryCard("onboarding_active", "Onboarding Aktif", String.valueOf(count), "info", "Sedang berjalan")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider adminExitSummaryWidget(DashboardRepository repository) {
        return new Widget(
                "admin_exit_summary", "Exit Clearance Aktif", ADMIN_ROLES, "exit-clearance", WidgetPriority.HIGH, 40,
                (actor, role, companyId, modules) -> {
                    long count = repository.countActiveExitCases(actor.tenantId(), companyId);
                    return DashboardWidgetDataResponse.cards("admin_exit_summary", role, companyId, List.of(
                            new SummaryCard("exit_active", "Exit Clearance Aktif", String.valueOf(count), "warning", "Perlu penyelesaian")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider adminInvitesSummaryWidget(DashboardRepository repository) {
        return new Widget(
                "admin_invites_summary", "Undangan Pengguna Pending", ADMIN_ROLES, null, WidgetPriority.HIGH, 50,
                (actor, role, companyId, modules) -> {
                    long count = repository.countPendingInvitations(actor.tenantId());
                    return DashboardWidgetDataResponse.cards("admin_invites_summary", role, companyId, List.of(
                            new SummaryCard("invites_pending", "Undangan User Pending", String.valueOf(count), "neutral", "Belum aktivasi")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider adminLeaveHighlightsWidget(DashboardRepository repository) {
        return new Widget(
                "admin_leave_highlights", "Pengajuan Cuti Terbaru", ADMIN_ROLES, "leave", WidgetPriority.LAZY, 60,
                (actor, role, companyId, modules) -> DashboardWidgetDataResponse.highlights(
                        "admin_leave_highlights", role, companyId,
                        repository.findAdminLeaveHighlights(actor.tenantId(), companyId))
        );
    }

    @Bean
    public DashboardWidgetProvider adminQuickLinksWidget() {
        return new Widget(
                "admin_quick_links", "Akses Cepat Admin", ADMIN_ROLES, null, WidgetPriority.LAZY, 70,
                (actor, role, companyId, modules) -> {
                    List<QuickLink> links = new ArrayList<>();
                    if (isEnabled(modules, "employee")) links.add(new QuickLink("Manajemen Karyawan", "employee"));
                    if (isEnabled(modules, "leave")) links.add(new QuickLink("Cuti & Approval", "leave"));
                    if (isEnabled(modules, "onboarding")) links.add(new QuickLink("Onboarding", "onboarding"));
                    if (isEnabled(modules, "exit-clearance")) links.add(new QuickLink("Exit & Clearance", "exitClearance"));
                    links.add(new QuickLink("Undangan Pengguna", "userInvitations"));
                    if ("SYSTEM_ADMIN".equals(role)) links.add(new QuickLink("Master Organisasi & Lokasi", "masterOrg"));
                    return DashboardWidgetDataResponse.quickLinks("admin_quick_links", role, companyId, links);
                }
        );
    }

    private static boolean isEnabled(Map<String, Boolean> modules, String key) {
        return modules == null || !Boolean.FALSE.equals(modules.get(key));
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
