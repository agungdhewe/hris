package hris.hrms.payroll.tax;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Kontrak terisolasi untuk kalkulasi PPh 21 (P-22 / C-05).
 *
 * <p>Seluruh logika perhitungan PPh 21 (TER Jan–Nov, rekalkulasi Pasal 17 Desember/masa terakhir,
 * metode GROSS/NETT/GROSS_UP/MIX, serta kategori pegawai khusus) wajib diisolasi di package ini
 * dengan parameter tarif ber-{@code effective_date} dari database (dilarang hardcode tarif di Java).</p>
 */
public interface Pph21TaxCalculator {

    BigDecimal calculateMonthlyTax(BigDecimal grossTaxableIncome, String ptkpCode, LocalDate effectiveDate);
}
