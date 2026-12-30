package hris.hrms.attendance.service;

import hris.hrms.attendance.dto.AttendanceDtos.PunchRequest;

import java.time.Instant;

/**
 * Strategy Pattern untuk validasi metode absensi (Geofence, QR Dinamis, Free).
 */
public interface AttendanceValidationStrategy {

    String methodCode();

    ValidationResult validate(long tenantId, PunchRequest request, Instant now);

    record ValidationResult(Long resolvedSiteId, String riskFlag) {}
}
