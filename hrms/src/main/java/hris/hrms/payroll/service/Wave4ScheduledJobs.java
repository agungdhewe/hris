package hris.hrms.payroll.service;

import hris.hrms.tenancy.TenantRlsService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Job terjadwal ShedLock untuk rilis slip gaji terjadwal ({@code scheduled_publish_at}, {@code P-16}).
 */
@Component
public class Wave4ScheduledJobs {

    private final JdbcTemplate jdbcTemplate;
    private final TenantRlsService tenantRlsService;
    private final PayrollService payrollService;
    private final Clock clock;

    public Wave4ScheduledJobs(
            JdbcTemplate jdbcTemplate,
            TenantRlsService tenantRlsService,
            PayrollService payrollService,
            Clock clock
    ) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.payrollService = Objects.requireNonNull(payrollService);
        this.clock = Objects.requireNonNull(clock);
    }

    @Scheduled(cron = "${app.payroll.publish-sweep-cron:0 */5 * * * *}")
    @SchedulerLock(name = "wave4ScheduledPayslipPublish", lockAtMostFor = "PT10M", lockAtLeastFor = "PT10S")
    public void runPayslipPublishSweep() {
        List<Long> activeTenants = jdbcTemplate.queryForList(
                "SELECT id FROM hrms.tenant WHERE is_active = true ORDER BY id",
                Long.class
        );
        Instant now = Instant.now(clock);
        for (Long tenantId : activeTenants) {
            tenantRlsService.executeInTenantTransaction(tenantId, () ->
                    payrollService.publishDueScheduledForTenant(tenantId, now));
        }
    }
}
