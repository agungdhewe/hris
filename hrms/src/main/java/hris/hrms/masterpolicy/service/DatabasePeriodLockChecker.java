package hris.hrms.masterpolicy.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Implementasi default {@link PeriodLockChecker} yang memeriksa tabel {@code hrms.payroll_period}
 * (aman dipanggil sebelum migrasi Gelombang 4 karena memeriksa keberadaan tabel terlebih dahulu).
 */
@Component
public class DatabasePeriodLockChecker implements PeriodLockChecker {

    private final JdbcTemplate jdbcTemplate;

    public DatabasePeriodLockChecker(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    @Override
    public boolean isDateLocked(long tenantId, Long companyId, LocalDate effectiveDate) {
        String tableExists = jdbcTemplate.queryForObject(
                "SELECT to_regclass('hrms.payroll_period')::text",
                String.class
        );
        if (tableExists == null) {
            return false;
        }
        Boolean locked = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS(
                    SELECT 1 FROM hrms.payroll_period
                    WHERE tenant_id = ?
                      AND (?::bigint IS NULL OR company_id = ?::bigint)
                      AND ? BETWEEN pay_period_start AND pay_period_end
                      AND status IN ('LOCKED', 'CLOSED')
                    FOR SHARE
                )
                """,
                Boolean.class,
                tenantId, companyId, companyId, Date.valueOf(effectiveDate)
        );
        return Boolean.TRUE.equals(locked);
    }
}
