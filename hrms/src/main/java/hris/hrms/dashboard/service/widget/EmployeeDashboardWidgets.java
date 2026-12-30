package hris.hrms.dashboard.service.widget;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.dashboard.dto.DashboardDtos.*;
import hris.hrms.dashboard.repository.DashboardRepository;
import hris.hrms.dashboard.service.DashboardWidgetProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Configuration
public class EmployeeDashboardWidgets {

    private static final Set<String> EMPLOYEE_ROLES = Set.of("EMPLOYEE");

    @Bean
    public DashboardWidgetProvider employeeLeaveBalanceWidget(DashboardRepository repository, Clock clock) {
        return new Widget(
                "employee_leave_balance", "Sisa Saldo Cuti", EMPLOYEE_ROLES, "leave", WidgetPriority.HIGH, 10,
                (actor, role, companyId, modules) -> {
                    LocalDate today = LocalDate.now(clock);
                    Long empId = repository.findOwnActiveEmploymentId(actor.tenantId(), actor.userId()).orElse(null);
                    BigDecimal balance = empId != null
                            ? repository.sumAvailableLeaveBalance(actor.tenantId(), empId, today.getYear())
                            : BigDecimal.ZERO;
                    return DashboardWidgetDataResponse.cards("employee_leave_balance", role, companyId, List.of(
                            new SummaryCard("leave_balance", "Sisa Saldo Cuti",
                                    balance.stripTrailingZeros().toPlainString() + " hari", "success", "Tahun " + today.getYear())
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider employeeNextShiftWidget(DashboardRepository repository, Clock clock) {
        return new Widget(
                "employee_next_shift", "Jadwal Shift Berikutnya", EMPLOYEE_ROLES, "shift", WidgetPriority.HIGH, 20,
                (actor, role, companyId, modules) -> {
                    LocalDate today = LocalDate.now(clock);
                    Long empId = repository.findOwnActiveEmploymentId(actor.tenantId(), actor.userId()).orElse(null);
                    String nextShift = empId != null
                            ? repository.findNextShiftSummary(actor.tenantId(), empId, today).orElse("Belum terjadwal")
                            : "Belum terjadwal";
                    return DashboardWidgetDataResponse.cards("employee_next_shift", role, companyId, List.of(
                            new SummaryCard("next_shift", "Jadwal Shift Berikutnya", nextShift, "info", "Jadwal aktif")
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider employeeTodayAttendanceWidget(DashboardRepository repository, Clock clock) {
        return new Widget(
                "employee_today_attendance", "Absensi Hari Ini", EMPLOYEE_ROLES, "attendance", WidgetPriority.HIGH, 30,
                (actor, role, companyId, modules) -> {
                    LocalDate today = LocalDate.now(clock);
                    Long empId = repository.findOwnActiveEmploymentId(actor.tenantId(), actor.userId()).orElse(null);
                    String status = empId != null
                            ? repository.findTodayAttendanceStatus(actor.tenantId(), empId, today).orElse("Belum absen")
                            : "Belum absen";
                    return DashboardWidgetDataResponse.cards("employee_today_attendance", role, companyId, List.of(
                            new SummaryCard("today_attendance", "Absensi Hari Ini", status, "neutral", today.toString())
                    ));
                }
        );
    }

    @Bean
    public DashboardWidgetProvider employeeRecentLeavesWidget(DashboardRepository repository) {
        return new Widget(
                "employee_recent_leaves", "Pengajuan Cuti Terbaru", EMPLOYEE_ROLES, "leave", WidgetPriority.LAZY, 40,
                (actor, role, companyId, modules) -> {
                    Long empId = repository.findOwnActiveEmploymentId(actor.tenantId(), actor.userId()).orElse(null);
                    List<HighlightItem> items = empId != null
                            ? repository.findOwnRecentLeaves(actor.tenantId(), empId)
                            : List.of();
                    return DashboardWidgetDataResponse.highlights("employee_recent_leaves", role, companyId, items);
                }
        );
    }

    @Bean
    public DashboardWidgetProvider employeeQuickLinksWidget() {
        return new Widget(
                "employee_quick_links", "Akses Cepat Karyawan", EMPLOYEE_ROLES, null, WidgetPriority.LAZY, 50,
                (actor, role, companyId, modules) -> {
                    List<QuickLink> links = new ArrayList<>();
                    if (modules == null || !Boolean.FALSE.equals(modules.get("leave"))) links.add(new QuickLink("Cuti & Approval", "leave"));
                    if (modules == null || !Boolean.FALSE.equals(modules.get("shift"))) links.add(new QuickLink("Shift & Jadwal Kerja", "shift"));
                    if (modules == null || !Boolean.FALSE.equals(modules.get("attendance"))) links.add(new QuickLink("Absensi & Lembur", "attendance"));
                    links.add(new QuickLink("Profil Saya", "profile"));
                    return DashboardWidgetDataResponse.quickLinks("employee_quick_links", role, companyId, links);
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
