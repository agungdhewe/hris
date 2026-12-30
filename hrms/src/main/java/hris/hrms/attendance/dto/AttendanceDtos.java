package hris.hrms.attendance.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record AttendanceDtos() {

    public record CreateGeofenceRequest(
            @NotNull Long siteId,
            @NotNull BigDecimal latitude,
            @NotNull BigDecimal longitude,
            @Min(1) int radiusMeters
    ) {}

    public record RegisterQrDeviceRequest(
            @NotNull Long siteId,
            @NotBlank String deviceCode,
            @Min(10) int rotationSeconds
    ) {}

    public record QrDeviceTokenResponse(long deviceId, String qrToken, Instant expiresAt) {}

    public record PunchRequest(
            @NotNull Long employmentId,
            Long siteId,
            @NotBlank String direction,
            @NotBlank String method,
            String overrideReason,
            BigDecimal latitude,
            BigDecimal longitude,
            BigDecimal gpsAccuracyMeters,
            String qrToken,
            Long selfieDocId,
            String externalDeviceId,
            String verificationMethod
    ) {}

    public record BreakPunchRequest(
            @NotNull Long employmentId,
            @NotBlank String action
    ) {}

    public record SubmitCorrectionRequest(
            @NotNull Long employmentId,
            @NotNull LocalDate shiftWorkDate,
            Instant requestedInAt,
            Instant requestedOutAt,
            @NotBlank String reason,
            Long attachmentDocId
    ) {}

    public record SubmitOvertimeRequest(
            @NotNull Long employmentId,
            @NotNull LocalDate workDate,
            Instant startAt,
            Instant endAt,
            @Min(1) int minutes,
            @NotBlank String source,
            String reason,
            Long attachmentDocId
    ) {}

    public record OvertimeUploadBatchRequest(
            boolean hybridMode,
            @NotNull List<SubmitOvertimeRequest> entries
    ) {}
}
