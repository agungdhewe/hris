package hris.hrms.payroll.tax;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class TaxModels {

    private TaxModels() {
    }

    public enum TaxCategory {
        PERMANENT,
        DAILY_NON_PERMANENT,
        NON_EMPLOYEE
    }

    public enum TaxMethod {
        GROSS,
        NETT,
        GROSS_UP,
        MIX
    }

    public record PtkpRef(String ptkpStatus, String terCategory, BigDecimal annualAmount) {
    }

    public record TerRateBracket(String terCategory, BigDecimal minGross, BigDecimal maxGross, BigDecimal ratePercent) {
    }

    public record Article17Bracket(int bracketOrder, BigDecimal minPkp, BigDecimal maxPkp, BigDecimal ratePercent) {
    }

    public record BpjsRateCapRef(String programCode, BigDecimal employerRate, BigDecimal employeeRate,
                                 BigDecimal salaryCap, BigDecimal salaryFloor) {
    }

    public record TaxTableSnapshot(
            PtkpRef ptkp,
            List<TerRateBracket> terBrackets,
            List<Article17Bracket> article17Brackets
    ) {
    }

    public record TaxCalculationInput(
            TaxCategory taxCategory,
            TaxMethod taxMethod,
            String ptkpStatus,
            LocalDate effectiveDate,
            int periodMonth,
            boolean isFinalTaxPeriod,
            BigDecimal currentRunTaxableGross,
            BigDecimal currentRunTaxableGrossUpPart,
            BigDecimal currentRunTaxableNettPart,
            BigDecimal priorRunsSameMonthGross,
            BigDecimal priorRunsSameMonthTaxWithheld,
            BigDecimal ytdAnnualGrossBeforeCurrent,
            BigDecimal ytdAnnualDeductions,
            BigDecimal ytdTaxWithheldBeforeCurrent
    ) {
    }

    public record TaxCalculationResult(
            BigDecimal taxAmount,
            BigDecimal taxAllowanceGrossUp,
            BigDecimal employerBorneTax,
            BigDecimal employeeDeductedTax,
            BigDecimal effectiveRatePercent,
            String schemeUsed
    ) {
    }

    public record BpjsCalculationResult(
            BigDecimal employeeTotal,
            BigDecimal employerTotal,
            BigDecimal jhtEmployee,
            BigDecimal jpEmployee,
            BigDecimal kesEmployee,
            BigDecimal jhtEmployer,
            BigDecimal jpEmployer,
            BigDecimal kesEmployer,
            BigDecimal jkkEmployer,
            BigDecimal jkmEmployer
    ) {
    }
}
