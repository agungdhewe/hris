package hris.hrms.career.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.career.domain.CareerModels.CareerHistoryRow;
import hris.hrms.career.dto.CareerDtos.CancelCareerRequest;
import hris.hrms.career.dto.CareerDtos.CreateCareerChangeRequest;
import hris.hrms.career.service.CareerService;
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
@RequestMapping("/api/v1/career")
public class CareerController {

    private final CareerService careerService;

    public CareerController(CareerService careerService) {
        this.careerService = Objects.requireNonNull(careerService);
    }

    @PostMapping
    public ResponseEntity<CareerHistoryRow> create(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateCareerChangeRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(careerService.create(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping
    public List<CareerHistoryRow> list(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Long employmentId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return careerService.list(actor, companyId, employmentId, status, page, size);
    }

    @PostMapping("/{id}/approve")
    public CareerHistoryRow approve(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest http
    ) {
        return careerService.approvePending(actor, id, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/{id}/cancel")
    public CareerHistoryRow cancel(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CancelCareerRequest request,
            HttpServletRequest http
    ) {
        return careerService.cancel(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }
}
