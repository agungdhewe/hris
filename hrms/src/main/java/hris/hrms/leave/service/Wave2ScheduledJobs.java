package hris.hrms.leave.service;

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
 * Job terjadwal ShedLock per jam (iterasi per {@code tenant_id}) untuk:
 * 1. Reminder & eskalasi SLA {@code OVERDUE}
 * 2. Kedaluwarsa otomatis {@code NEED_REVISION} -> {@code EXPIRED} (melepas {@code reserved})
 */
@Component
public class Wave2ScheduledJobs {

    private final JdbcTemplate jdbcTemplate;
    private final TenantRlsService tenantRlsService;
    private final LeaveService leaveService;
    private final Clock clock;

    public Wave2ScheduledJobs(
            JdbcTemplate jdbcTemplate,
            TenantRlsService tenantRlsService,
            LeaveService leaveService,
            Clock clock
    ) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.leaveService = Objects.requireNonNull(leaveService);
        this.clock = Objects.requireNonNull(clock);
    }

    @Scheduled(cron = "${app.leave.sla-sweep-cron:0 0 * * * *}")
    @SchedulerLock(name = "wave2SlaAndRevisionSweep", lockAtMostFor = "PT10M", lockAtLeastFor = "PT10S")
    public void runHourlySweep() {
        List<Long> activeTenants = jdbcTemplate.queryForList(
                "SELECT id FROM hrms.tenant WHERE is_active = true ORDER BY id",
                Long.class
        );
        Instant now = Instant.now(clock);
        for (Long tenantId : activeTenants) {
            tenantRlsService.executeInTenantTransaction(tenantId, () -> leaveService.expireOverdueRevisionsForTenant(tenantId, now));
        }
    }
}
