package hris.hrms.dashboard.service.widget;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.dashboard.dto.DashboardDtos.*;
import hris.hrms.dashboard.repository.DashboardRepository;
import hris.hrms.dashboard.service.DashboardWidgetProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Widget dashboard khusus {@code CLIENT_SUPERVISOR} (hanya penempatan, shift, dan exit clearance klien;
 * dilarang keras menampilkan gaji, NIK, NPWP, rekening, dokumen pribadi, atau SP).
 */
@Configuration
public class ClientSupervisorDashboardWidgets {

    private static final Set<String> CLIENT_ROLES = Set.of("CLIENT_SUPERVISOR");

    @Bean
    public DashboardWidgetProvider clientPlacementsSummaryWidget(DashboardRepository repository) {
        return new Widget(
                "client_placements_summary", "Karyawan Penempatan Aktif", CLIENT_ROLES, null, WidgetPriority.HIGH, 10,
                (actor, role, companyId, modules) -> {
                    long count = repository.countClientPlacements(actor.tenantId(), companyId);
                    return DashboardWidgetDataResponse.cards("client_placements_summary", role, companyId, List.of(
                            new SummaryCard("client_placements", "Karyawan Penempatan Aktif", String.valueOf(count), "info", "Lingkup Work Company")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider clientShiftsSummaryWidget(DashboardRepository repository, Clock clock) {
        return new Widget(
                "client_shifts_summary", "Jadwal Shift Aktif", CLIENT_ROLES, "shift", WidgetPriority.HIGH, 20,
                (actor, role, companyId, modules) -> {
                    long count = repository.countActiveClientShifts(actor.tenantId(), companyId, LocalDate.now(clock));
                    return DashboardWidgetDataResponse.cards("client_shifts_summary", role, companyId, List.of(
                            new SummaryCard("client_shifts", "Jadwal Shift Aktif", String.valueOf(count), "success", "Mulai hari ini")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider clientExitClearanceWidget(DashboardRepository repository) {
        return new Widget(
                "client_exit_clearance", "Exit Clearance Klien Pending", CLIENT_ROLES, "exit-clearance", WidgetPriority.HIGH, 30,
                (actor, role, companyId, modules) -> {
                    long count = repository.countPendingClientClearanceItems(actor.tenantId(), companyId);
                    return DashboardWidgetDataResponse.cards("client_exit_clearance", role, companyId, List.of(
                            new SummaryCard("client_exit_pending", "Exit Clearance Klien Pending", String.valueOf(count), "warning", "Aset perusahaan klien")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider clientPlacementHighlightsWidget(DashboardRepository repository) {
        return new Widget(
                "client_placement_highlights", "Daftar Penempatan Aktif", CLIENT_ROLES, null, WidgetPriority.LAZY, 40,
                (actor, role, companyId, modules) -> DashboardWidgetDataResponse.highlights(
                        "client_placement_highlights", role, companyId,
                        repository.findClientPlacementHighlights(actor.tenantId(), companyId))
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
