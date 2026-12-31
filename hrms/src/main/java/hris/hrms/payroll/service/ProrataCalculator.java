package hris.hrms.payroll.service;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

/**
 * Strategy kalkulasi prorata ({@code P-14}) & pembulatan {@code BigDecimal}.
 * Presisi antara: skala 6 {@code HALF_UP}; pembulatan akhir: 0 desimal {@code HALF_UP} + opsi kelipatan.
 */
@Component
public class ProrataCalculator {

    public enum ProrataMethod {
        WORKING_DAYS,
        CALENDAR_DAYS,
        FIXED_30_DAYS,
        FIXED_DIVISOR
    }

    public record CompensationSegment(
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            BigDecimal monthlyAmount
    ) {
    }

    private static final BigDecimal THIRTY = new BigDecimal("30");

    /**
     * Menghitung nominal komponen gaji bersegmen (mendukung perubahan gaji/mutasi tengah bulan / mid-month split).
     *
     * @param segments         daftar segmen kompensasi effective-dated dalam periode
     * @param periodStart      tanggal awal periode payroll
     * @param periodEnd        tanggal akhir periode payroll
     * @param activeStart      tanggal mulai aktif karyawan (join date)
     * @param activeEnd        tanggal akhir aktif karyawan (end date, nullable)
     * @param method           metode pembagi prorata ({@code P-14})
     * @param fixedDivisor     pembagi tetap jika {@code method == FIXED_DIVISOR}
     * @param holidays         daftar hari libur nasional/perusahaan untuk {@code WORKING_DAYS}
     * @param isProrated       {@code false} jika komponen dibayar penuh tanpa prorata
     * @param roundingMultiple kelipatan pembulatan akhir (mis. 1, 100, 1000)
     * @return nominal akhir hasil prorata dan pembulatan
     */
    public BigDecimal calculateSegmentedAmount(
            List<CompensationSegment> segments,
            LocalDate periodStart,
            LocalDate periodEnd,
            LocalDate activeStart,
            LocalDate activeEnd,
            ProrataMethod method,
            int fixedDivisor,
            Set<LocalDate> holidays,
            boolean isProrated,
            int roundingMultiple
    ) {
        if (segments == null || segments.isEmpty()) {
            return BigDecimal.ZERO;
        }
        // Irisan rentang aktif karyawan terhadap rentang periode payroll
        LocalDate effStart = activeStart.isAfter(periodStart) ? activeStart : periodStart;
        LocalDate effEnd = activeEnd != null && activeEnd.isBefore(periodEnd) ? activeEnd : periodEnd;
        if (effEnd.isBefore(effStart)) {
            return BigDecimal.ZERO;
        }

        if (!isProrated) {
            return applyFinalRounding(segments.getLast().monthlyAmount(), roundingMultiple);
        }

        BigDecimal total = BigDecimal.ZERO;
        int denominator = computeDenominator(periodStart, periodEnd, method, fixedDivisor, holidays);
        if (denominator <= 0) {
            return BigDecimal.ZERO;
        }

        for (CompensationSegment seg : segments) {
            LocalDate segStart = seg.effectiveFrom().isAfter(effStart) ? seg.effectiveFrom() : effStart;
            LocalDate segEnd = seg.effectiveTo() != null && seg.effectiveTo().isBefore(effEnd) ? seg.effectiveTo() : effEnd;
            if (segEnd.isBefore(segStart)) {
                continue;
            }
            // Rasio menggunakan skala 6 desimal HALF_UP agar akumulasi multi-segmen tetap akurat sebelum pembulatan akhir
            int numerator = computeNumerator(segStart, segEnd, periodStart, periodEnd, method, denominator, holidays);
            BigDecimal ratio = BigDecimal.valueOf(numerator)
                    .divide(BigDecimal.valueOf(denominator), 6, RoundingMode.HALF_UP);
            total = total.add(seg.monthlyAmount().multiply(ratio).setScale(6, RoundingMode.HALF_UP));
        }

        return applyFinalRounding(total, roundingMultiple);
    }

    /**
     * Membulatkan nominal akhir ke 0 desimal {@code HALF_UP} dan kelipatan tertentu (mis. Rp 100 atau Rp 1.000).
     *
     * @param value            nominal hasil perhitungan
     * @param roundingMultiple kelipatan pembulatan (&lt;= 1 berarti tanpa kelipatan tambahan)
     * @return nominal terbulatkan
     */
    public BigDecimal applyFinalRounding(BigDecimal value, int roundingMultiple) {
        BigDecimal rounded = value.setScale(0, RoundingMode.HALF_UP);
        if (roundingMultiple <= 1) {
            return rounded;
        }
        BigDecimal mult = BigDecimal.valueOf(roundingMultiple);
        return rounded.divide(mult, 0, RoundingMode.HALF_UP).multiply(mult);
    }

    private int computeDenominator(
            LocalDate periodStart, LocalDate periodEnd, ProrataMethod method, int fixedDivisor, Set<LocalDate> holidays
    ) {
        return switch (method) {
            case WORKING_DAYS -> countWorkingDays(periodStart, periodEnd, holidays);
            case CALENDAR_DAYS -> (int) (ChronoUnit.DAYS.between(periodStart, periodEnd) + 1);
            case FIXED_30_DAYS -> 30;
            case FIXED_DIVISOR -> Math.max(fixedDivisor, 1);
        };
    }

    private int computeNumerator(
            LocalDate segStart, LocalDate segEnd, LocalDate periodStart, LocalDate periodEnd,
            ProrataMethod method, int denominator, Set<LocalDate> holidays
    ) {
        if (segStart.equals(periodStart) && segEnd.equals(periodEnd)) {
            return denominator;
        }
        return switch (method) {
            case WORKING_DAYS -> countWorkingDays(segStart, segEnd, holidays);
            case CALENDAR_DAYS, FIXED_DIVISOR -> (int) (ChronoUnit.DAYS.between(segStart, segEnd) + 1);
            case FIXED_30_DAYS -> {
                long days = ChronoUnit.DAYS.between(segStart, segEnd) + 1;
                yield (int) Math.min(days, 30);
            }
        };
    }

    private int countWorkingDays(LocalDate start, LocalDate end, Set<LocalDate> holidays) {
        int count = 0;
        LocalDate cur = start;
        while (!cur.isAfter(end)) {
            DayOfWeek dow = cur.getDayOfWeek();
            boolean weekend = dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
            boolean holiday = holidays != null && holidays.contains(cur);
            if (!weekend && !holiday) {
                count++;
            }
            cur = cur.plusDays(1);
        }
        return count;
    }
}
