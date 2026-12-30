package hris.hrms.disciplinary.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.disciplinary.domain.DisciplinaryModels.DisciplinaryRecordRow;
import hris.hrms.disciplinary.dto.DisciplinaryDtos.IssueDisciplinaryRequest;
import hris.hrms.disciplinary.dto.DisciplinaryDtos.RevokeDisciplinaryRequest;
import hris.hrms.disciplinary.service.DisciplinaryService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/disciplinary")
public class DisciplinaryController {

    private final DisciplinaryService disciplinaryService;

    public DisciplinaryController(DisciplinaryService disciplinaryService) {
        this.disciplinaryService = Objects.requireNonNull(disciplinaryService);
    }

    @PostMapping
    public ResponseEntity<DisciplinaryRecordRow> issue(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody IssueDisciplinaryRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(disciplinaryService.issue(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping
    public List<DisciplinaryRecordRow> list(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long employerCompanyId,
            @RequestParam(required = false) Long employmentId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return disciplinaryService.list(actor, employerCompanyId, employmentId, status, page, size);
    }

    @GetMapping("/{id}")
    public DisciplinaryRecordRow getById(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long id
    ) {
        return disciplinaryService.getById(actor, id);
    }

    @PostMapping("/{id}/revoke")
    public DisciplinaryRecordRow revoke(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody RevokeDisciplinaryRequest request,
            HttpServletRequest http
    ) {
        return disciplinaryService.revoke(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }
}
