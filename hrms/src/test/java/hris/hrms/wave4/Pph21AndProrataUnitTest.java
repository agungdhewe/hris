package hris.hrms.wave4;

import hris.hrms.payroll.service.ProrataCalculator;
import hris.hrms.payroll.service.ProrataCalculator.CompensationSegment;
import hris.hrms.payroll.service.ProrataCalculator.ProrataMethod;
import hris.hrms.payroll.tax.*;
import hris.hrms.payroll.tax.TaxModels.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class Pph21AndProrataUnitTest {

    private static final TaxTableSnapshot SAMPLE_TABLE = new TaxTableSnapshot(
            new PtkpRef("TK/0", "A", new BigDecimal("54000000")),
            List.of(
                    new TerRateBracket("A", BigDecimal.ZERO, new BigDecimal("5400000"), BigDecimal.ZERO),
                    new TerRateBracket("A", new BigDecimal("5400000.01"), new BigDecimal("10000000"), new BigDecimal("2.00")),
                    new TerRateBracket("A", new BigDecimal("10000000.01"), new BigDecimal("20000000"), new BigDecimal("5.00")),
                    new TerRateBracket("A", new BigDecimal("20000000.01"), null, new BigDecimal("10.00"))
            ),
            List.of(
                    new Article17Bracket(1, BigDecimal.ZERO, new BigDecimal("60000000"), new BigDecimal("5.00")),
                    new Article17Bracket(2, new BigDecimal("60000000.01"), new BigDecimal("250000000"), new BigDecimal("15.00")),
                    new Article17Bracket(3, new BigDecimal("250000000.01"), new BigDecimal("500000000"), new BigDecimal("25.00")),
                    new Article17Bracket(4, new BigDecimal("500000000.01"), new BigDecimal("5000000000"), new BigDecimal("30.00")),
                    new Article17Bracket(5, new BigDecimal("5000000000.01"), null, new BigDecimal("35.00"))
            )
    );

    private final Pph21TaxCalculator calculator = new Pph21TaxCalculator(
            mock(TaxReferenceRepository.class),
            List.of(new PermanentEmployeeTaxStrategy(), new DailyNonPermanentTaxStrategy(), new NonEmployeeTaxStrategy())
    );

    @Test
    void terMonthlyAggregation_thrCrossesBracket_andGrossNettGrossUpMix() {
        // 1. Regular run Jan: 8,000,000 -> TER A 2% = 160,000 (GROSS)
        TaxCalculationResult reg = calculator.calculateWithSnapshot(new TaxCalculationInput(
                TaxCategory.PERMANENT, TaxMethod.GROSS, "TK/0", LocalDate.of(2026, 1, 25),
                1, false, new BigDecimal("8000000"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
        ), SAMPLE_TABLE);
        assertEquals(new BigDecimal("160000"), reg.taxAmount());
        assertEquals(new BigDecimal("160000"), reg.employeeDeductedTax());
        assertEquals(BigDecimal.ZERO, reg.employerBorneTax());

        // 2. OFF_CYCLE THR in same month: +8,000,000 -> total month = 16,000,000 -> TER A 5% = 800,000 - 160,000 = 640,000
        TaxCalculationResult thr = calculator.calculateWithSnapshot(new TaxCalculationInput(
                TaxCategory.PERMANENT, TaxMethod.GROSS, "TK/0", LocalDate.of(2026, 1, 25),
                1, false, new BigDecimal("8000000"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("8000000"), new BigDecimal("160000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
        ), SAMPLE_TABLE);
        assertEquals(new BigDecimal("640000"), thr.taxAmount());

        // 3. NETT: employer bears tax
        TaxCalculationResult nett = calculator.calculateWithSnapshot(new TaxCalculationInput(
                TaxCategory.PERMANENT, TaxMethod.NETT, "TK/0", LocalDate.of(2026, 1, 25),
                1, false, new BigDecimal("8000000"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
        ), SAMPLE_TABLE);
        assertEquals(new BigDecimal("160000"), nett.employerBorneTax());
        assertEquals(BigDecimal.ZERO, nett.employeeDeductedTax());

        // 4. GROSS_UP: allowance equals tax
        TaxCalculationResult grossUp = calculator.calculateWithSnapshot(new TaxCalculationInput(
                TaxCategory.PERMANENT, TaxMethod.GROSS_UP, "TK/0", LocalDate.of(2026, 1, 25),
                1, false, new BigDecimal("8000000"), new BigDecimal("8000000"), BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
        ), SAMPLE_TABLE);
        assertTrue(grossUp.taxAllowanceGrossUp().compareTo(BigDecimal.ZERO) > 0);
        assertEquals(grossUp.taxAmount(), grossUp.taxAllowanceGrossUp());

        // 5. MIX: half NETT, half GROSS
        TaxCalculationResult mix = calculator.calculateWithSnapshot(new TaxCalculationInput(
                TaxCategory.PERMANENT, TaxMethod.MIX, "TK/0", LocalDate.of(2026, 1, 25),
                1, false, new BigDecimal("8000000"), BigDecimal.ZERO, new BigDecimal("4000000"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
        ), SAMPLE_TABLE);
        assertEquals(new BigDecimal("80000"), mix.employerBorneTax());
        assertEquals(new BigDecimal("80000"), mix.employeeDeductedTax());
    }

    @Test
    void article17DecemberRecalculation_progressiveBrackets() {
        // Annual gross = 120,000,000 (110M Jan-Nov + 10M Dec), deductions = 6,000,000, PTKP TK/0 = 54,000,000
        // PKP = 120M - 6M - 54M = 60,000,000 -> 5% * 60M = 3,000,000
        // Prior withheld Jan-Nov = 2,200,000 -> Dec tax = 800,000
        TaxCalculationResult dec = calculator.calculateWithSnapshot(new TaxCalculationInput(
                TaxCategory.PERMANENT, TaxMethod.GROSS, "TK/0", LocalDate.of(2026, 12, 25),
                12, true, new BigDecimal("10000000"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("110000000"),
                new BigDecimal("6000000"), new BigDecimal("2200000")
        ), SAMPLE_TABLE);
        assertEquals("ARTICLE_17", dec.schemeUsed());
        assertEquals(new BigDecimal("800000"), dec.taxAmount());
    }

    @Test
    void prorataCalculator_segmentedAndRoundingMultiples() {
        ProrataCalculator prorata = new ProrataCalculator();
        // June 2026: 1-15 (15 cal days) @ 10,000,000; 16-30 (15 cal days) @ 12,000,000 => 5,000,000 + 6,000,000 = 11,000,000
        BigDecimal split = prorata.calculateSegmentedAmount(
                List.of(
                        new CompensationSegment(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15), new BigDecimal("10000000")),
                        new CompensationSegment(LocalDate.of(2026, 6, 16), LocalDate.of(2026, 6, 30), new BigDecimal("12000000"))
                ),
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30),
                LocalDate.of(2026, 1, 1), null,
                ProrataMethod.CALENDAR_DAYS, 30, Set.of(), true, 1
        );
        assertEquals(new BigDecimal("11000000"), split);

        // Rounding multiple 1000
        assertEquals(new BigDecimal("1235000"), prorata.applyFinalRounding(new BigDecimal("1234567"), 1000));
    }
}
