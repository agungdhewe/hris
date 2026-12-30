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
            int numerator = computeNumerator(segStart, segEnd, periodStart, periodEnd, method, denominator, holidays);
            BigDecimal ratio = BigDecimal.valueOf(numerator)
                    .divide(BigDecimal.valueOf(denominator), 6, RoundingMode.HALF_UP);
            total = total.add(seg.monthlyAmount().multiply(ratio).setScale(6, RoundingMode.HALF_UP));
        }

        return applyFinalRounding(total, roundingMultiple);
    }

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
