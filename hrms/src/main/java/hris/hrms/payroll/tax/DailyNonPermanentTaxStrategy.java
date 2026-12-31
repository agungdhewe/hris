package hris.hrms.payroll.tax;

import hris.hrms.payroll.tax.TaxModels.TaxCalculationInput;
import hris.hrms.payroll.tax.TaxModels.TaxCalculationResult;
import hris.hrms.payroll.tax.TaxModels.TaxCategory;
import hris.hrms.payroll.tax.TaxModels.TaxMethod;
import hris.hrms.payroll.tax.TaxModels.TaxTableSnapshot;
import hris.hrms.payroll.tax.TaxModels.TerRateBracket;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Strategy PPh 21 Pegawai Tidak Tetap / Harian (PP 58/2023).
 */
@Component
public class DailyNonPermanentTaxStrategy implements Pph21CategoryStrategy {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Override
    public TaxCategory supportedCategory() {
        return TaxCategory.DAILY_NON_PERMANENT;
    }

    /**
     * Menghitung PPh 21 pegawai harian/tidak tetap menggunakan tarif TER harian PP 58/2023.
     *
     * @param input data bruto harian dan metode pajak ({@code GROSS}/{@code NETT})
     * @param table snapshot tarif TER dari database
     * @return hasil PPh 21 yang ditanggung karyawan atau pemberi kerja
     */
    @Override
    public TaxCalculationResult calculate(TaxCalculationInput input, TaxTableSnapshot table) {
        BigDecimal gross = input.currentRunTaxableGross() != null ? input.currentRunTaxableGross() : BigDecimal.ZERO;
        BigDecimal ratePercent = findTerRate(table.terBrackets(), gross);
        BigDecimal tax = gross.multiply(ratePercent).divide(HUNDRED, 0, RoundingMode.HALF_UP);
        // Pada mode NETT pajak ditanggung perusahaan (employerBorne), sedangkan GROSS memotong THP karyawan
        BigDecimal employerBorne = input.taxMethod() == TaxMethod.NETT ? tax : BigDecimal.ZERO;
        BigDecimal employeeDeducted = input.taxMethod() == TaxMethod.NETT ? BigDecimal.ZERO : tax;
        return new TaxCalculationResult(tax, BigDecimal.ZERO, employerBorne, employeeDeducted, ratePercent, "DAILY_NON_PERMANENT");
    }

    private static BigDecimal findTerRate(List<TerRateBracket> brackets, BigDecimal gross) {
        for (TerRateBracket b : brackets) {
            boolean aboveMin = gross.compareTo(b.minGross()) >= 0;
            boolean belowMax = b.maxGross() == null || gross.compareTo(b.maxGross()) <= 0;
            if (aboveMin && belowMax) {
                return b.ratePercent();
            }
        }
        return brackets.isEmpty() ? BigDecimal.ZERO : brackets.getLast().ratePercent();
    }
}
