package hris.hrms.audit.controller;

import hris.hrms.audit.dto.AuditLogDtos.AuditLogDetailResponse;
import hris.hrms.audit.dto.AuditLogDtos.AuditLogFilter;
import hris.hrms.audit.dto.AuditLogDtos.AuditLogSummaryItem;
import hris.hrms.audit.service.AuditQueryService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Controller read-only penelusuran dan export {@code audit_log}.
 * Tidak menyediakan endpoint mutasi (create/update/delete).
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditLogController {

    private final AuditQueryService auditQueryService;

    public AuditLogController(AuditQueryService auditQueryService) {
        this.auditQueryService = Objects.requireNonNull(auditQueryService);
    }

    @GetMapping
    public List<AuditLogSummaryItem> search(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String actorType,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) String correlationId,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return auditQueryService.search(actor, new AuditLogFilter(
                from, to, actorType, actorId, action, entityType, entityId,
                companyId, correlationId, sortBy, sortDir, page, size
        ));
    }

    @GetMapping("/{eventId}")
    public AuditLogDetailResponse getDetail(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("eventId") long eventId
    ) {
        return auditQueryService.getDetail(actor, eventId);
    }

    @GetMapping("/export/csv")
    public ResponseEntity<String> exportCsv(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String actorType,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) String correlationId,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletRequest http
    ) {
        String csv = auditQueryService.exportCsv(actor, new AuditLogFilter(
                from, to, actorType, actorId, action, entityType, entityId,
                companyId, correlationId, sortBy, sortDir, 0, 100
        ), http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"audit-logs.csv\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csv);
    }
}
