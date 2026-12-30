package hris.hrms.employee.service;

import hris.hrms.employee.port.DocumentStoragePort;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Seeder foto sample khusus profile {@code local}/{@code dev} yang mengunggah
 * {@code shared-db/pic/<employee_id>.jpg} ke bucket privat RustFS menggunakan object key
 * UUID acak + prefix {@code tenant_id} ({@code doc_category = 'PROFILE_PHOTO'}, {@code scan_status = 'CLEAN'}).
 */
@Component
@Profile({"local", "dev"})
@ConditionalOnProperty(prefix = "app.dev", name = "seed-sample-photos", havingValue = "true")
public class DevSamplePhotoSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevSamplePhotoSeeder.class);

    private final JdbcTemplate jdbcTemplate;
    private final TenantRlsService tenantRlsService;
    private final DocumentStoragePort storagePort;

    public DevSamplePhotoSeeder(
            JdbcTemplate jdbcTemplate,
            TenantRlsService tenantRlsService,
            DocumentStoragePort storagePort
    ) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.storagePort = Objects.requireNonNull(storagePort);
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        Path picDir = Files.isDirectory(Path.of("..", "shared-db", "pic"))
                ? Path.of("..", "shared-db", "pic")
                : Path.of("shared-db", "pic");
        if (!Files.isDirectory(picDir)) {
            log.info("Direktori sample foto tidak ditemukan: {}", picDir);
            return;
        }
        List<Long> tenantIds = jdbcTemplate.queryForList(
                "SELECT id FROM hrms.tenant WHERE tenant_code = 'DEMO-CORP' AND is_active = true",
                Long.class
        );
        for (Long tenantId : tenantIds) {
            int count = seedPhotosForTenant(tenantId, picDir);
            if (count > 0) {
                log.info("DevSamplePhotoSeeder uploaded {} profile photos for tenant_id={}.", count, tenantId);
            }
        }
    }

    public int seedPhotosForTenant(long tenantId, Path picDirectory) throws IOException {
        if (picDirectory == null || !Files.isDirectory(picDirectory)) {
            log.info("Direktori sample foto tidak ditemukan: {}", picDirectory);
            return 0;
        }
        return tenantRlsService.executeInTenantTransaction(tenantId, () -> {
            List<EmpPersonRow> rows = jdbcTemplate.query(
                    """
                    SELECT e.id AS employment_id, e.person_id
                    FROM hrms.employment e
                    WHERE e.tenant_id = ?
                      AND NOT EXISTS (
                          SELECT 1 FROM hrms.person_document d
                          WHERE d.tenant_id = e.tenant_id
                            AND d.person_id = e.person_id
                            AND d.doc_category = 'PROFILE_PHOTO'
                            AND d.deleted_at IS NULL
                      )
                    ORDER BY e.id
                    LIMIT 153
                    """,
                    (rs, rowNum) -> new EmpPersonRow(rs.getLong("employment_id"), rs.getLong("person_id")),
                    tenantId
            );
            int uploaded = 0;
            for (EmpPersonRow row : rows) {
                Path photoPath = picDirectory.resolve(row.employmentId() + ".jpg");
                if (!Files.isRegularFile(photoPath)) {
                    continue;
                }
                try {
                    byte[] bytes = Files.readAllBytes(photoPath);
                    FileValidationUtil.ValidatedFile validated = FileValidationUtil.validate("PROFILE_PHOTO", bytes);
                    String storageKey = tenantId + "/" + UUID.randomUUID();
                    storagePort.putObject(storageKey, bytes, validated.detectedMimeType());
                    jdbcTemplate.update(
                            """
                            INSERT INTO hrms.person_document (
                                tenant_id, person_id, employment_id, doc_category, storage_key,
                                original_filename, mime_type, size_bytes, scan_status, is_temporary
                            ) VALUES (?, ?, ?, 'PROFILE_PHOTO', ?, ?, ?, ?, 'CLEAN', false)
                            """,
                            tenantId, row.personId(), row.employmentId(), storageKey,
                            row.employmentId() + ".jpg", validated.detectedMimeType(), validated.sizeBytes()
                    );
                    uploaded++;
                } catch (Exception ex) {
                    log.warn("Gagal mengunggah sample foto untuk employment_id={}", row.employmentId());
                }
            }
            return uploaded;
        });
    }

    private record EmpPersonRow(long employmentId, long personId) {}
}
