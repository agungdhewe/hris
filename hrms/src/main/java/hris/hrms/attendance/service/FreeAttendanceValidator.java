package hris.hrms.attendance.service;

import hris.hrms.attendance.dto.AttendanceDtos.PunchRequest;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Validator mode {@code FREE} (lapangan/remote) tanpa blokir radius geofence.
 */
@Component
public class FreeAttendanceValidator implements AttendanceValidationStrategy {

    @Override
    public String methodCode() {
        return "FREE";
    }

    @Override
    public ValidationResult validate(long tenantId, PunchRequest request, Instant now) {
        return new ValidationResult(request.siteId(), null);
    }
}
