package hris.hrms.payroll.tax;

import hris.hrms.payroll.tax.TaxModels.TaxCalculationInput;
import hris.hrms.payroll.tax.TaxModels.TaxCalculationResult;
import hris.hrms.payroll.tax.TaxModels.TaxCategory;
import hris.hrms.payroll.tax.TaxModels.TaxTableSnapshot;

/**
 * Strategy kalkulasi PPh 21 berdasarkan kategori pegawai ({@code P-22}).
 */
public interface Pph21CategoryStrategy {

    TaxCategory supportedCategory();

    TaxCalculationResult calculate(TaxCalculationInput input, TaxTableSnapshot table);
}
