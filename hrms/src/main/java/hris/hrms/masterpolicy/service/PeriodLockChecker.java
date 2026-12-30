package hris.hrms.masterpolicy.service;

import java.time.LocalDate;

/**
 * Kontrak pengecekan apakah suatu tanggal efektif jatuh pada {@code payroll_period}
 * berstatus {@code LOCKED} atau {@code CLOSED} (BR-MP-06 / BR-MP-07).
 */
public interface PeriodLockChecker {

    boolean isDateLocked(long tenantId, Long companyId, LocalDate effectiveDate);
}
