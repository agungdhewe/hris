package hris.hrms.employee.service;

import hris.hrms.employee.port.DocumentStoragePort;
import hris.hrms.tenancy.TenantRlsService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Job terjadwal ber-ShedLock (iterasi per tenant_id) untuk membersihkan dokumen
 * temporary/orphan yang berusia > 24 jam di RustFS dan database (M-01, TC-EMP-E05).
 */
@Component
public class OrphanDocumentCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(OrphanDocumentCleanupJob.class);

    private final JdbcTemplate jdbcTemplate;
    private final TenantRlsService tenantRlsService;
    private final DocumentStoragePort storagePort;
    private final Clock clock;

    public OrphanDocumentCleanupJob(
            JdbcTemplate jdbcTemplate,
            TenantRlsService tenantRlsService,
            DocumentStoragePort storagePort,
            Clock clock
    ) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.storagePort = Objects.requireNonNull(storagePort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Scheduled(cron = "${app.document.orphan-cleanup-cron:0 15 * * * *}")
    @SchedulerLock(name = "orphanDocumentCleanup", lockAtMostFor = "PT10M", lockAtLeastFor = "PT10S")
    public void cleanupOrphanDocuments() {
        List<Long> activeTenants = jdbcTemplate.queryForList(
                "SELECT id FROM hrms.tenant WHERE is_active = true ORDER BY id",
                Long.class
        );
        Instant cutoff = Instant.now(clock).minus(Duration.ofHours(24));
        for (Long tenantId : activeTenants) {
            tenantRlsService.executeInTenantTransaction(tenantId, () -> cleanupForTenant(tenantId, cutoff));
        }
    }

    public int cleanupForTenant(long tenantId, Instant cutoff) {
        List<OrphanDoc> orphans = jdbcTemplate.query(
                """
                SELECT id, storage_key
                FROM hrms.person_document
                WHERE tenant_id = ? AND is_temporary = true AND created_at < ?
                ORDER BY id
                LIMIT 100
                """,
                (rs, rowNum) -> new OrphanDoc(rs.getLong("id"), rs.getString("storage_key")),
                tenantId, Timestamp.from(cutoff)
        );
        int deleted = 0;
        for (OrphanDoc doc : orphans) {
            try {
                storagePort.deleteObject(doc.storageKey());
                jdbcTemplate.update("DELETE FROM hrms.person_document WHERE tenant_id = ? AND id = ?", tenantId, doc.id());
                deleted++;
            } catch (Exception ex) {
                log.warn("Gagal menghapus dokumen orphan id={} tenant_id={}", doc.id(), tenantId);
            }
        }
        return deleted;
    }

    private record OrphanDoc(long id, String storageKey) {}
}
