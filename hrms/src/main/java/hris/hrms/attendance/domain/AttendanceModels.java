package hris.hrms.attendance.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record AttendanceModels() {

    public record SiteGeofenceRow(long id, long siteId, BigDecimal latitude, BigDecimal longitude, int radiusMeters) {}

    public record QrKioskDeviceRow(long id, long siteId, String deviceCode, String secretHash, int rotationSeconds, String status) {}

    public record AttendanceLocationRuleRow(long id, long employmentId, String validationMode, boolean requireQr, boolean requireLiveSelfie) {}

    public record AttendanceLogRow(
            long id,
            long tenantId,
            long employmentId,
            Long siteId,
            LocalDate shiftWorkDate,
            String direction,
            String suggestedDirection,
            boolean directionOverridden,
            String method,
            Instant punchedAt,
            String riskFlag
    ) {}

    public record BreakLogRow(long id, long attendanceLogInId, LocalDate shiftWorkDate, Instant breakOutAt, Instant breakInAt, String status) {}

    public record AttendanceSummaryRow(
            long id,
            long employmentId,
            Long workCompanyId,
            Long siteId,
            LocalDate shiftWorkDate,
            String status,
            int lateMinutes,
            int earlyLeaveMinutes,
            int excessBreakMinutes,
            int netWorkMinutes,
            boolean missingOut
    ) {}

    public record OvertimeEntryRow(
            long id,
            long employmentId,
            LocalDate workDate,
            int minutes,
            String source,
            String status,
            boolean backdate,
            String reason
    ) {}
}
