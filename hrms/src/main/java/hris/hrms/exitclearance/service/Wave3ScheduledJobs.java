package hris.hrms.exitclearance.service;

import hris.hrms.career.service.CareerService;
import hris.hrms.disciplinary.service.DisciplinaryService;
import hris.hrms.mutation.service.MutationService;
import hris.hrms.tenancy.TenantRlsService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

/**
 * Job terjadwal ShedLock per jam (iterasi per {@code tenant_id}, evaluasi {@code site.timezone}) untuk:
 * 1. Penerapan otomatis {@code career_history} & {@code mutation_request} berstatus {@code SCHEDULED}.
 * 2. Perubahan otomatis {@code disciplinary_record} {@code ACTIVE -> EXPIRED} setelah {@code end_date}.
 * 3. Pencabutan akses operasional & Redis session setelah {@code last_working_day}.
 */
@Component
public class Wave3ScheduledJobs {

    private final JdbcTemplate jdbcTemplate;
    private final TenantRlsService tenantRlsService;
    private final CareerService careerService;
    private final MutationService mutationService;
    private final DisciplinaryService disciplinaryService;
    private final ExitClearanceService exitClearanceService;
    private final Clock clock;

    public Wave3ScheduledJobs(
            JdbcTemplate jdbcTemplate,
            TenantRlsService tenantRlsService,
            CareerService careerService,
            MutationService mutationService,
            DisciplinaryService disciplinaryService,
            ExitClearanceService exitClearanceService,
            Clock clock
    ) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.careerService = Objects.requireNonNull(careerService);
        this.mutationService = Objects.requireNonNull(mutationService);
        this.disciplinaryService = Objects.requireNonNull(disciplinaryService);
        this.exitClearanceService = Objects.requireNonNull(exitClearanceService);
        this.clock = Objects.requireNonNull(clock);
    }

    @Scheduled(cron = "${app.lifecycle.hourly-sweep-cron:0 5 * * * *}")
    @SchedulerLock(name = "wave3LifecycleHourlySweep", lockAtMostFor = "PT10M", lockAtLeastFor = "PT10S")
    public void runHourlySweep() {
        List<Long> activeTenants = jdbcTemplate.queryForList(
                "SELECT id FROM hrms.tenant WHERE is_active = true ORDER BY id",
                Long.class
        );
        Instant now = Instant.now(clock);
        for (Long tenantId : activeTenants) {
            tenantRlsService.executeInTenantTransaction(tenantId, () -> {
                ZoneId tenantZone = resolveTenantZone(tenantId);
                LocalDate localToday = LocalDate.ofInstant(now, tenantZone);
                careerService.applyScheduledForTenant(tenantId, localToday, now);
                mutationService.applyScheduledForTenant(tenantId, localToday, now);
                disciplinaryService.expirePastDueForTenant(tenantId, localToday);
                exitClearanceService.revokeExpiredAccessForTenant(tenantId, localToday, now);
                return null;
            });
        }
    }

    private ZoneId resolveTenantZone(long tenantId) {
        List<String> zones = jdbcTemplate.queryForList("""
                SELECT timezone FROM hrms.site
                WHERE tenant_id = ? AND is_active = true
                ORDER BY is_head_office DESC, id ASC
                LIMIT 1
                """, String.class, tenantId);
        if (!zones.isEmpty() && zones.getFirst() != null && !zones.getFirst().isBlank()) {
            try {
                return ZoneId.of(zones.getFirst());
            } catch (Exception ignored) {
                return ZoneId.of("UTC");
            }
        }
        return ZoneId.of("UTC");
    }
}
