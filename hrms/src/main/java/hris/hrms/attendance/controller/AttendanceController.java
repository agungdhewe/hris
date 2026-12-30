package hris.hrms.attendance.controller;

import hris.hrms.attendance.domain.AttendanceModels.AttendanceLogRow;
import hris.hrms.attendance.domain.AttendanceModels.AttendanceSummaryRow;
import hris.hrms.attendance.domain.AttendanceModels.OvertimeEntryRow;
import hris.hrms.attendance.dto.AttendanceDtos.*;
import hris.hrms.attendance.service.AttendanceService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/attendance")
public class AttendanceController {

    private final AttendanceService attendanceService;

    public AttendanceController(AttendanceService attendanceService) {
        this.attendanceService = Objects.requireNonNull(attendanceService);
    }

    @PostMapping("/geofences")
    public ResponseEntity<Map<String, Long>> createGeofence(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateGeofenceRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", attendanceService.createGeofence(actor, request, idempotencyKey)));
    }

    @PostMapping("/qr-devices")
    public ResponseEntity<Map<String, Long>> registerQrDevice(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody RegisterQrDeviceRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", attendanceService.registerQrDevice(actor, request, idempotencyKey)));
    }

    @GetMapping("/qr-devices/{deviceId}/token")
    public QrDeviceTokenResponse getKioskToken(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("deviceId") long deviceId
    ) {
        return attendanceService.getKioskToken(actor, deviceId);
    }

    @PostMapping("/qr-devices/{deviceId}/revoke")
    public ResponseEntity<Void> revokeQrDevice(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("deviceId") long deviceId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            HttpServletRequest http
    ) {
        attendanceService.revokeQrDevice(actor, deviceId, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/punch")
    public ResponseEntity<AttendanceLogRow> punch(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody PunchRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(attendanceService.punch(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PostMapping("/breaks")
    public ResponseEntity<Void> punchBreak(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody BreakPunchRequest request
    ) {
        attendanceService.punchBreak(actor, request, idempotencyKey);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/corrections")
    public ResponseEntity<Map<String, Long>> submitCorrection(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody SubmitCorrectionRequest request,
            HttpServletRequest http
    ) {
        long id = attendanceService.submitCorrection(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", id));
    }

    @PostMapping("/overtimes")
    public ResponseEntity<OvertimeEntryRow> submitOvertime(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody SubmitOvertimeRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(attendanceService.submitOvertime(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/summaries")
    public List<AttendanceSummaryRow> listSummaries(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return attendanceService.listSummaries(actor, from, to, page, size);
    }

    @GetMapping("/overtimes")
    public List<OvertimeEntryRow> listOvertimeEntries(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return attendanceService.listOvertimeEntries(actor, from, to, page, size);
    }
}
