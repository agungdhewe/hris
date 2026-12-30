package hris.hrms.payroll.tax;

import hris.hrms.payroll.tax.TaxModels.Article17Bracket;
import hris.hrms.payroll.tax.TaxModels.BpjsRateCapRef;
import hris.hrms.payroll.tax.TaxModels.PtkpRef;
import hris.hrms.payroll.tax.TaxModels.TaxTableSnapshot;
import hris.hrms.payroll.tax.TaxModels.TerRateBracket;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

/**
 * Mengambil seluruh tabel tarif regulasi PPh 21 & BPJS dari database berdasarkan {@code effective_date}.
 * Tidak ada angka tarif yang di-hardcode di kode Java.
 */
@Repository
public class TaxReferenceRepository {

    private final JdbcTemplate jdbcTemplate;

    public TaxReferenceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public TaxTableSnapshot loadTaxTable(LocalDate effectiveDate, String ptkpStatus) {
        String normalizedPtkp = ptkpStatus != null && !ptkpStatus.isBlank() ? ptkpStatus.trim().toUpperCase() : "TK/0";
        PtkpRef ptkp = jdbcTemplate.query("""
                SELECT ptkp_status, ter_category, annual_amount
                FROM hrms.tax_ptkp
                WHERE effective_date <= ? AND ptkp_status = ? AND is_active = true
                ORDER BY effective_date DESC
                LIMIT 1
                """, (rs, i) -> new PtkpRef(
                rs.getString("ptkp_status"),
                rs.getString("ter_category"),
                rs.getBigDecimal("annual_amount")
        ), Date.valueOf(effectiveDate), normalizedPtkp).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Referensi tax_ptkp tidak ditemukan untuk status: " + normalizedPtkp));

        List<TerRateBracket> terBrackets = jdbcTemplate.query("""
                SELECT ter_category, min_gross, max_gross, rate_percent
                FROM hrms.tax_ter_rate
                WHERE ter_category = ?
                  AND effective_date = (
                      SELECT MAX(effective_date) FROM hrms.tax_ter_rate WHERE effective_date <= ? AND ter_category = ?
                  )
                ORDER BY min_gross ASC
                """, (rs, i) -> new TerRateBracket(
                rs.getString("ter_category"),
                rs.getBigDecimal("min_gross"),
                rs.getBigDecimal("max_gross"),
                rs.getBigDecimal("rate_percent")
        ), ptkp.terCategory(), Date.valueOf(effectiveDate), ptkp.terCategory());

        List<Article17Bracket> art17 = jdbcTemplate.query("""
                SELECT bracket_order, min_pkp, max_pkp, rate_percent
                FROM hrms.tax_article17_bracket
                WHERE effective_date = (
                    SELECT MAX(effective_date) FROM hrms.tax_article17_bracket WHERE effective_date <= ?
                )
                ORDER BY bracket_order ASC
                """, (rs, i) -> new Article17Bracket(
                rs.getInt("bracket_order"),
                rs.getBigDecimal("min_pkp"),
                rs.getBigDecimal("max_pkp"),
                rs.getBigDecimal("rate_percent")
        ), Date.valueOf(effectiveDate));

        return new TaxTableSnapshot(ptkp, terBrackets, art17);
    }

    public List<BpjsRateCapRef> loadBpjsRates(LocalDate effectiveDate) {
        return jdbcTemplate.query("""
                SELECT program_code, employer_rate, employee_rate, salary_cap, salary_floor
                FROM hrms.bpjs_rate_cap
                WHERE effective_date = (
                    SELECT MAX(effective_date) FROM hrms.bpjs_rate_cap WHERE effective_date <= ?
                )
                ORDER BY program_code ASC
                """, (rs, i) -> new BpjsRateCapRef(
                rs.getString("program_code"),
                rs.getBigDecimal("employer_rate"),
                rs.getBigDecimal("employee_rate"),
                rs.getBigDecimal("salary_cap"),
                rs.getBigDecimal("salary_floor")
        ), Date.valueOf(effectiveDate));
    }
}
