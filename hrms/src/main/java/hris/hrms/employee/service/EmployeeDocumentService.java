package hris.hrms.employee.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.employee.domain.EmployeeModels.PersonDocumentRow;
import hris.hrms.employee.dto.EmployeeDtos.DocumentUploadResponse;
import hris.hrms.employee.port.DocumentStoragePort;
import hris.hrms.employee.port.MalwareScannerPort;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Layanan upload, download (streaming proxy terotorisasi), dan soft delete dokumen sensitif di RustFS.
 */
@Service
public class EmployeeDocumentService {

    private static final Set<String> ALLOWED_DOC_ROLES = Set.of("SYSTEM_ADMIN", "HR_ADMIN", "PAYROLL_OFFICER", "AUDITOR");

    private final EmployeeRepository repository;
    private final TenantRlsService tenantRlsService;
    private final DocumentStoragePort storagePort;
    private final MalwareScannerPort malwareScanner;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public EmployeeDocumentService(
            EmployeeRepository repository,
            TenantRlsService tenantRlsService,
            DocumentStoragePort storagePort,
            MalwareScannerPort malwareScanner,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.storagePort = Objects.requireNonNull(storagePort);
        this.malwareScanner = Objects.requireNonNull(malwareScanner);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public record DocumentStream(PersonDocumentRow metadata, InputStream stream) {}

    public DocumentUploadResponse uploadDocument(
            HrisSessionPrincipal actor,
            long personId,
            Long employmentId,
            String docCategory,
            String originalFilename,
            byte[] bytes,
            boolean temporary,
            UUID idempotencyKey,
            String ip,
            String ua
    ) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat mengunggah dokumen.");
        }
        String category = docCategory.trim().toUpperCase(Locale.ROOT);
        FileValidationUtil.ValidatedFile validated = FileValidationUtil.validate(category, bytes);
        String safeFilename = (originalFilename != null && !originalFilename.isBlank())
                ? originalFilename.replaceAll("[^A-Za-z0-9._-]", "_")
                : "document";

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyService.IdempotencyResult res = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/employees/" + personId + "/documents",
                    personId + "|" + category + "|" + safeFilename + "|" + validated.sizeBytes(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        repository.findPersonById(actor.tenantId(), personId)
                                .orElseThrow(() -> new ResourceNotFoundException("Person tidak ditemukan."));
                        MalwareScannerPort.ScanStatus scanStatus = malwareScanner.scan(bytes, validated.detectedMimeType());
                        String storageKey = actor.tenantId() + "/" + UUID.randomUUID();
                        storagePort.putObject(storageKey, bytes, validated.detectedMimeType());

                        long docId = repository.insertDocument(
                                actor.tenantId(), personId, employmentId, category, storageKey,
                                safeFilename, validated.detectedMimeType(), validated.sizeBytes(),
                                scanStatus.name(), temporary, actor.userId(), Instant.now(clock)
                        );
                        recordAudit(actor, "DOCUMENT_UPLOADED", String.valueOf(docId),
                                Map.of("personId", personId, "category", category, "scanStatus", scanStatus.name()),
                                null, ip, ua);
                        DocumentUploadResponse resp = new DocumentUploadResponse(
                                docId, category, safeFilename, validated.detectedMimeType(),
                                validated.sizeBytes(), scanStatus.name()
                        );
                        return new IdempotencyService.IdempotencyResult(201, objectMapper.writeValueAsString(resp), false);
                    }
            );
            return objectMapper.readValue(res.responseBodyJson(), DocumentUploadResponse.class);
        });
    }

    public List<PersonDocumentRow> listDocuments(HrisSessionPrincipal actor, long personId) {
        requireDocReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(
                actor.tenantId(),
                () -> repository.listDocumentsByPerson(actor.tenantId(), personId)
        );
    }

    public DocumentStream downloadDocument(HrisSessionPrincipal actor, long documentId, String ip, String ua) {
        requireDocReadAccess(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            PersonDocumentRow doc = repository.findDocumentById(actor.tenantId(), documentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Dokumen tidak ditemukan."));
            if (!"CLEAN".equals(doc.scanStatus())) {
                throw new AccessDeniedException("Dokumen belum lolos pemindaian malware (status: " + doc.scanStatus() + ").");
            }
            InputStream stream = storagePort.getObjectStream(doc.storageKey());
            recordAudit(actor, "DOCUMENT_DOWNLOADED", String.valueOf(documentId),
                    Map.of("personId", doc.personId(), "category", doc.docCategory()), null, ip, ua);
            return new DocumentStream(doc, stream);
        });
    }

    public void softDeleteDocument(
            HrisSessionPrincipal actor, long documentId, String reason,
            UUID idempotencyKey, String ip, String ua
    ) {
        if (!actor.roles().contains("SYSTEM_ADMIN") && !actor.roles().contains("HR_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN atau HR_ADMIN yang dapat menghapus dokumen.");
        }
        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "DELETE /api/v1/employees/documents/" + documentId,
                    reason.trim(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        PersonDocumentRow doc = repository.findDocumentById(actor.tenantId(), documentId)
                                .orElseThrow(() -> new ResourceNotFoundException("Dokumen tidak ditemukan."));
                        repository.softDeleteDocument(actor.tenantId(), documentId, actor.userId(), reason.trim(), Instant.now(clock));
                        recordAudit(actor, "DOCUMENT_DELETED", String.valueOf(documentId),
                                Map.of("personId", doc.personId(), "category", doc.docCategory()), reason.trim(), ip, ua);
                        return new IdempotencyService.IdempotencyResult(204, "{}", false);
                    }
            );
            return null;
        });
    }

    private static void requireDocReadAccess(HrisSessionPrincipal actor) {
        if (actor.roles().stream().noneMatch(ALLOWED_DOC_ROLES::contains)) {
            throw new AccessDeniedException("Anda tidak memiliki akses ke dokumen pribadi karyawan.");
        }
    }

    private void recordAudit(
            HrisSessionPrincipal actor, String action, String entityId,
            Map<String, ?> after, String reason, String ip, String ua
    ) {
        String cid = MDC.get(CorrelationIdFilter.MDC_KEY);
        auditLogService.record(new AuditEventRequest(
                actor.tenantId(), null, AuditEventRequest.ActorType.USER, actor.userId(),
                String.join(",", actor.roles()), null, action, "person_document", entityId,
                null, after, reason, ip, ua, (cid != null && !cid.isBlank()) ? cid : UUID.randomUUID().toString()
        ));
    }
}
