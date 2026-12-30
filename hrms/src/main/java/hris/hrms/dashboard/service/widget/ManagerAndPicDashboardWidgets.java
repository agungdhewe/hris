package hris.hrms.dashboard.service.widget;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.dashboard.dto.DashboardDtos.*;
import hris.hrms.dashboard.repository.DashboardRepository;
import hris.hrms.dashboard.service.DashboardWidgetProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Configuration
public class ManagerAndPicDashboardWidgets {

    private static final Set<String> MANAGER_ROLES = Set.of("MANAGER");
    private static final Set<String> PIC_ROLES = Set.of("UNIT_PIC");

    @Bean
    public DashboardWidgetProvider managerTeamSummaryWidget(DashboardRepository repository) {
        return new Widget(
                "manager_team_summary", "Anggota Tim / Unit", MANAGER_ROLES, null, WidgetPriority.HIGH, 10,
                (actor, role, companyId, modules) -> {
                    Long unitId = repository.findActorUnitId(actor.tenantId(), actor.userId()).orElse(null);
                    long teamCount = repository.countUnitTeamMembers(actor.tenantId(), companyId, unitId);
                    return DashboardWidgetDataResponse.cards("manager_team_summary", role, companyId, List.of(
                            new SummaryCard("team_members", "Anggota Tim / Unit", String.valueOf(teamCount), "info", "Penempatan aktif")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider managerPendingApprovalsWidget(DashboardRepository repository) {
        return new Widget(
                "manager_pending_approvals", "Menunggu Approval Anda", MANAGER_ROLES, "leave", WidgetPriority.HIGH, 20,
                (actor, role, companyId, modules) -> {
                    long cnt = repository.countPendingApprovalsForUser(actor.tenantId(), actor.userId());
                    return DashboardWidgetDataResponse.cards("manager_pending_approvals", role, companyId, List.of(
                            new SummaryCard("approvals_pending", "Menunggu Approval Anda", String.valueOf(cnt),
                                    cnt > 0 ? "warning" : "neutral", "Cuti, lembur & koreksi")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider managerUnitOnboardingWidget(DashboardRepository repository) {
        return new Widget(
                "manager_unit_onboarding", "Tugas Onboarding Unit", MANAGER_ROLES, "onboarding", WidgetPriority.LAZY, 30,
                (actor, role, companyId, modules) -> {
                    Long unitId = repository.findActorUnitId(actor.tenantId(), actor.userId()).orElse(null);
                    long cnt = repository.countPendingOnboardingTasksByUnit(actor.tenantId(), unitId);
                    return DashboardWidgetDataResponse.cards("manager_unit_onboarding", role, companyId, List.of(
                            new SummaryCard("unit_onboarding_pending", "Tugas Onboarding Unit", String.valueOf(cnt), "neutral", "Status PENDING")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider managerUnitExitWidget(DashboardRepository repository) {
        return new Widget(
                "manager_unit_exit", "Exit Clearance Unit", MANAGER_ROLES, "exit-clearance", WidgetPriority.LAZY, 40,
                (actor, role, companyId, modules) -> {
                    Long unitId = repository.findActorUnitId(actor.tenantId(), actor.userId()).orElse(null);
                    long cnt = repository.countPendingExitItemsByUnit(actor.tenantId(), unitId);
                    return DashboardWidgetDataResponse.cards("manager_unit_exit", role, companyId, List.of(
                            new SummaryCard("unit_exit_pending", "Exit Clearance Unit", String.valueOf(cnt), "warning", "Status PENDING")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider unitPicOnboardingWidget(DashboardRepository repository) {
        return new Widget(
                "unit_pic_onboarding", "Tugas Onboarding Unit", PIC_ROLES, "onboarding", WidgetPriority.HIGH, 10,
                (actor, role, companyId, modules) -> {
                    Long unitId = repository.findActorUnitId(actor.tenantId(), actor.userId()).orElse(null);
                    long cnt = repository.countPendingOnboardingTasksByUnit(actor.tenantId(), unitId);
                    return DashboardWidgetDataResponse.cards("unit_pic_onboarding", role, companyId, List.of(
                            new SummaryCard("pic_onboarding_pending", "Tugas Onboarding Unit", String.valueOf(cnt), "info", "Perlu diselesaikan")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider unitPicExitWidget(DashboardRepository repository) {
        return new Widget(
                "unit_pic_exit", "Exit Clearance Unit", PIC_ROLES, "exit-clearance", WidgetPriority.HIGH, 20,
                (actor, role, companyId, modules) -> {
                    Long unitId = repository.findActorUnitId(actor.tenantId(), actor.userId()).orElse(null);
                    long cnt = repository.countPendingExitItemsByUnit(actor.tenantId(), unitId);
                    return DashboardWidgetDataResponse.cards("unit_pic_exit", role, companyId, List.of(
                            new SummaryCard("pic_exit_pending", "Exit Clearance Unit", String.valueOf(cnt), "warning", "Perlu verifikasi aset")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider unitPicTaskHighlightsWidget(DashboardRepository repository) {
        return new Widget(
                "unit_pic_task_highlights", "Daftar Tugas Onboarding Pending", PIC_ROLES, "onboarding", WidgetPriority.LAZY, 30,
                (actor, role, companyId, modules) -> {
                    Long unitId = repository.findActorUnitId(actor.tenantId(), actor.userId()).orElse(null);
                    return DashboardWidgetDataResponse.highlights(
                            "unit_pic_task_highlights", role, companyId,
                            repository.findUnitPendingTaskHighlights(actor.tenantId(), unitId));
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
