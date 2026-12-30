package hris.hrms.shift.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.DeactivateRequest;
import hris.hrms.shift.domain.ShiftModels.ShiftAssignmentRow;
import hris.hrms.shift.domain.ShiftModels.ShiftRow;
import hris.hrms.shift.dto.ShiftDtos.CreateShiftAssignmentRequest;
import hris.hrms.shift.dto.ShiftDtos.CreateShiftRequest;
import hris.hrms.shift.dto.ShiftDtos.ImportPreviewResponse;
import hris.hrms.shift.service.ShiftService;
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
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/shifts")
public class ShiftController {

    private final ShiftService shiftService;

    public ShiftController(ShiftService shiftService) {
        this.shiftService = Objects.requireNonNull(shiftService);
    }

    @PostMapping
    public ResponseEntity<ShiftRow> createShift(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateShiftRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(shiftService.createShift(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping
    public List<ShiftRow> listShifts(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        return shiftService.listShifts(actor, page, size);
    }

    @PostMapping("/{id}/deactivate")
    public ResponseEntity<Void> deactivateShift(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeactivateRequest request,
            HttpServletRequest http
    ) {
        shiftService.deactivateShift(actor, id, request.reason(), idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/assignments")
    public ResponseEntity<ShiftAssignmentRow> assignShift(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateShiftAssignmentRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(shiftService.assignShift(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/assignments")
    public List<ShiftAssignmentRow> listAssignments(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        return shiftService.listAssignments(actor, fromDate, toDate, page, size);
    }

    @PostMapping("/import/preview")
    public ImportPreviewResponse previewImport(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam("file") MultipartFile file
    ) throws IOException {
        return shiftService.previewCsvImport(actor, new String(file.getBytes(), StandardCharsets.UTF_8));
    }

    @PostMapping("/import/commit")
    public ResponseEntity<Map<String, Integer>> commitImport(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestParam("file") MultipartFile file,
            HttpServletRequest http
    ) throws IOException {
        int imported = shiftService.commitCsvImport(
                actor, new String(file.getBytes(), StandardCharsets.UTF_8),
                idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("imported", imported));
    }
}
