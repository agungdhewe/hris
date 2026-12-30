package hris.hrms.employee.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.employee.domain.EmployeeModels.PersonDocumentRow;
import hris.hrms.employee.dto.EmployeeDtos.DocumentUploadResponse;
import hris.hrms.employee.service.EmployeeDocumentService;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.DeactivateRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Controller upload & streaming proxy terotorisasi untuk dokumen sensitif karyawan di RustFS.
 */
@RestController
@RequestMapping("/api/v1/employees")
public class EmployeeDocumentController {

    private final EmployeeDocumentService documentService;

    public EmployeeDocumentController(EmployeeDocumentService documentService) {
        this.documentService = Objects.requireNonNull(documentService);
    }

    @PostMapping("/{personId}/documents")
    public ResponseEntity<DocumentUploadResponse> upload(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("personId") long personId,
            @RequestParam(required = false) Long employmentId,
            @RequestParam String docCategory,
            @RequestParam(defaultValue = "false") boolean temporary,
            @RequestParam("file") MultipartFile file,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest http
    ) throws IOException {
        DocumentUploadResponse resp = documentService.uploadDocument(
                actor, personId, employmentId, docCategory, file.getOriginalFilename(),
                file.getBytes(), temporary, idempotencyKey,
                http.getRemoteAddr(), http.getHeader("User-Agent")
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(resp);
    }

    @GetMapping("/{personId}/documents")
    public List<PersonDocumentRow> listDocuments(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("personId") long personId
    ) {
        return documentService.listDocuments(actor, personId);
    }

    @GetMapping("/documents/{documentId}/download")
    public ResponseEntity<InputStreamResource> download(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("documentId") long documentId,
            HttpServletRequest http
    ) {
        EmployeeDocumentService.DocumentStream docStream = documentService.downloadDocument(
                actor, documentId, http.getRemoteAddr(), http.getHeader("User-Agent")
        );
        PersonDocumentRow meta = docStream.metadata();
        return ResponseEntity.ok()
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + meta.originalFilename() + "\"")
                .contentType(MediaType.parseMediaType(meta.mimeType()))
                .body(new InputStreamResource(docStream.stream()));
    }

    @DeleteMapping("/documents/{documentId}")
    public ResponseEntity<Void> softDelete(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("documentId") long documentId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeactivateRequest request,
            HttpServletRequest http
    ) {
        documentService.softDeleteDocument(
                actor, documentId, request.reason(), idempotencyKey,
                http.getRemoteAddr(), http.getHeader("User-Agent")
        );
        return ResponseEntity.noContent().build();
    }
}
