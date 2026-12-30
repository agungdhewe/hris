package hris.hrms.attendance.service;

import hris.hrms.attendance.domain.AttendanceModels.SiteGeofenceRow;
import hris.hrms.attendance.dto.AttendanceDtos.PunchRequest;
import hris.hrms.attendance.repository.AttendanceRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Validator absensi berbasis Geofencing (Haversine) + heuristik akurasi GPS.
 */
@Component
public class GeofenceAttendanceValidator implements AttendanceValidationStrategy {

    private static final double EARTH_RADIUS_M = 6_371_000.0;
    private static final double MAX_ACCEPTABLE_ACCURACY_M = 150.0;

    private final AttendanceRepository repository;

    public GeofenceAttendanceValidator(AttendanceRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    @Override
    public String methodCode() {
        return "GEOFENCE";
    }

    @Override
    public ValidationResult validate(long tenantId, PunchRequest request, Instant now) {
        if (request.siteId() == null || request.latitude() == null || request.longitude() == null) {
            throw new IllegalArgumentException("Site dan koordinat GPS wajib diisi untuk absensi Geofence.");
        }
        List<SiteGeofenceRow> fences = repository.findActiveGeofencesBySite(tenantId, request.siteId());
        if (fences.isEmpty()) {
            throw new IllegalArgumentException("Geofence belum dikonfigurasi untuk site ini.");
        }

        double lat = request.latitude().doubleValue();
        double lng = request.longitude().doubleValue();
        boolean inside = fences.stream().anyMatch(f ->
                haversineMeters(lat, lng, f.latitude().doubleValue(), f.longitude().doubleValue()) <= f.radiusMeters()
        );
        if (!inside) {
            throw new IllegalArgumentException("Lokasi Anda berada di luar radius geofence lokasi kerja.");
        }

        String riskFlag = null;
        if (request.gpsAccuracyMeters() != null && request.gpsAccuracyMeters().doubleValue() > MAX_ACCEPTABLE_ACCURACY_M) {
            riskFlag = "LOW_GPS_ACCURACY";
        }
        return new ValidationResult(request.siteId(), riskFlag);
    }

    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_M * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
