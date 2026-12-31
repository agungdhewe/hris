package hris.hrms.payroll.tax;

import hris.hrms.payroll.tax.TaxModels.TaxCalculationInput;
import hris.hrms.payroll.tax.TaxModels.TaxCalculationResult;
import hris.hrms.payroll.tax.TaxModels.TaxCategory;
import hris.hrms.payroll.tax.TaxModels.TaxMethod;
import hris.hrms.payroll.tax.TaxModels.TaxTableSnapshot;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Strategy PPh 21 untuk Pegawai Tidak Tetap / Harian dan Bukan Pegawai (mengacu bracket DB Pasal 17).
 */
@Component
public class NonEmployeeTaxStrategy implements Pph21CategoryStrategy {

    private static final BigDecimal HALF = new BigDecimal("0.50");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Override
    public TaxCategory supportedCategory() {
        return TaxCategory.NON_EMPLOYEE;
    }

    /**
     * Menghitung PPh 21 Bukan Pegawai dengan DPP 50% dari penghasilan bruto dan tarif progresif Pasal 17.
     *
     * @param input data penghasilan bruto dan metode pajak
     * @param table snapshot bracket Pasal 17 dari database
     * @return hasil kalkulasi PPh 21 Bukan Pegawai
     */
    @Override
    public TaxCalculationResult calculate(TaxCalculationInput input, TaxTableSnapshot table) {
        BigDecimal gross = input.currentRunTaxableGross() != null ? input.currentRunTaxableGross() : BigDecimal.ZERO;
        // Sesuai aturan PPh 21 Bukan Pegawai, Dasar Pengenaan Pajak (DPP) adalah 50% dari bruto
        BigDecimal dpp = gross.multiply(HALF).setScale(0, RoundingMode.HALF_UP);
        BigDecimal tax = PermanentEmployeeTaxStrategy.computeProgressiveArticle17(table.article17Brackets(), dpp);
        BigDecimal rate = gross.compareTo(BigDecimal.ZERO) > 0
                ? tax.multiply(HUNDRED).divide(gross, 4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        BigDecimal employerBorne = input.taxMethod() == TaxMethod.NETT ? tax : BigDecimal.ZERO;
        BigDecimal employeeDeducted = input.taxMethod() == TaxMethod.NETT ? BigDecimal.ZERO : tax;
        return new TaxCalculationResult(tax, BigDecimal.ZERO, employerBorne, employeeDeducted, rate, "NON_EMPLOYEE");
    }
}
