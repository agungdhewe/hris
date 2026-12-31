package hris.hrms.payroll.tax;

import hris.hrms.payroll.tax.TaxModels.BpjsCalculationResult;
import hris.hrms.payroll.tax.TaxModels.BpjsRateCapRef;
import hris.hrms.payroll.tax.TaxModels.TaxCalculationInput;
import hris.hrms.payroll.tax.TaxModels.TaxCalculationResult;
import hris.hrms.payroll.tax.TaxModels.TaxCategory;
import hris.hrms.payroll.tax.TaxModels.TaxTableSnapshot;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Mesin pajak PPh 21 & BPJS terisolasi ({@code hris.hrms.payroll.tax}, {@code P-22}).
 * Seluruh tarif dibaca dari tabel database ber-{@code effective_date}.
 */
@Service
public class Pph21TaxCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private final TaxReferenceRepository referenceRepository;
    private final Map<TaxCategory, Pph21CategoryStrategy> strategies = new EnumMap<>(TaxCategory.class);

    /**
     * Membuat instance mesin kalkulator PPh 21 dengan mendaftarkan seluruh strategy kategori pegawai.
     *
     * @param referenceRepository repositori tabel tarif pajak &amp; BPJS berbasis {@code effective_date}
     * @param strategyList        daftar implementasi {@link Pph21CategoryStrategy} yang aktif
     */
    public Pph21TaxCalculator(TaxReferenceRepository referenceRepository, List<Pph21CategoryStrategy> strategyList) {
        this.referenceRepository = Objects.requireNonNull(referenceRepository);
        for (Pph21CategoryStrategy s : strategyList) {
            strategies.put(s.supportedCategory(), s);
        }
    }

    /**
     * Menghitung PPh 21 untuk satu input kalkulasi dengan memuat snapshot tarif sesuai tanggal efektif dan PTKP.
     *
     * @param input data penghasilan, kategori pajak, metode, dan akumulasi YTD/bulanan
     * @return hasil kalkulasi PPh 21 (pajak terutang, tunjangan gross-up, beban perusahaan/karyawan, skema)
     * @throws IllegalStateException jika strategy kategori pajak tidak ditemukan
     */
    public TaxCalculationResult calculate(TaxCalculationInput input) {
        TaxTableSnapshot table = referenceRepository.loadTaxTable(input.effectiveDate(), input.ptkpStatus());
        return calculateWithSnapshot(input, table);
    }

    /**
     * Menghitung PPh 21 menggunakan {@link TaxTableSnapshot} yang sudah dimuat (menghindari query berulang saat batch payroll).
     *
     * @param input data penghasilan dan parameter pajak karyawan
     * @param table snapshot tarif TER, Pasal 17, dan PTKP pada tanggal efektif
     * @return hasil kalkulasi PPh 21
     * @throws IllegalStateException jika strategy kategori pajak tidak tersedia
     */
    public TaxCalculationResult calculateWithSnapshot(TaxCalculationInput input, TaxTableSnapshot table) {
        // Fallback ke PERMANENT agar karyawan dengan kategori default tetap terhitung jika tidak ada override khusus
        Pph21CategoryStrategy strategy = strategies.getOrDefault(
                input.taxCategory(),
                strategies.get(TaxCategory.PERMANENT)
        );
        if (strategy == null) {
            throw new IllegalStateException("Strategi pajak tidak tersedia untuk kategori: " + input.taxCategory());
        }
        return strategy.calculate(input, table);
    }

    /**
     * Memuat snapshot tabel tarif PPh 21 berdasarkan {@code effectiveDate} dan kode PTKP.
     *
     * @param effectiveDate tanggal efektif periode/pembayaran pajak
     * @param ptkpStatus    kode status PTKP (mis. TK/0, K/1)
     * @return snapshot tabel tarif pajak dari database
     */
    public TaxTableSnapshot loadSnapshot(LocalDate effectiveDate, String ptkpStatus) {
        return referenceRepository.loadTaxTable(effectiveDate, ptkpStatus);
    }

    /**
     * Menghitung iuran BPJS Kesehatan &amp; Ketenagakerjaan (JHT, JP, JKK, JKM) berdasarkan tarif dan batas atas/bawah DB.
     *
     * @param bpjsBasisSalary upah dasar perhitungan BPJS
     * @param effectiveDate   tanggal efektif tarif BPJS
     * @return rincian iuran porsi karyawan dan pemberi kerja (dibulatkan 0 desimal {@code HALF_UP})
     */
    public BpjsCalculationResult calculateBpjs(BigDecimal bpjsBasisSalary, LocalDate effectiveDate) {
        if (bpjsBasisSalary == null || bpjsBasisSalary.compareTo(BigDecimal.ZERO) <= 0) {
            return new BpjsCalculationResult(
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        List<BpjsRateCapRef> refs = referenceRepository.loadBpjsRates(effectiveDate);
        BigDecimal jhtEmp = BigDecimal.ZERO, jpEmp = BigDecimal.ZERO, kesEmp = BigDecimal.ZERO;
        BigDecimal jhtEr = BigDecimal.ZERO, jpEr = BigDecimal.ZERO, kesEr = BigDecimal.ZERO, jkkEr = BigDecimal.ZERO, jkmEr = BigDecimal.ZERO;

        for (BpjsRateCapRef ref : refs) {
            BigDecimal basis = bpjsBasisSalary;
            // Terapkan cap atas upah BPJS (mis. batas atas BPJS Kesehatan / JP) agar iuran tidak melebihi plafon regulasi
            if (ref.salaryCap() != null && basis.compareTo(ref.salaryCap()) > 0) {
                basis = ref.salaryCap();
            }
            // Terapkan floor bawah upah BPJS sesuai regulasi jika upah dasar di bawah batas minimum program
            if (ref.salaryFloor() != null && basis.compareTo(ref.salaryFloor()) < 0) {
                basis = ref.salaryFloor();
            }
            // Pembulatan 0 desimal HALF_UP per program sebelum dijumlahkan ke total iuran
            BigDecimal empAmt = basis.multiply(ref.employeeRate()).divide(HUNDRED, 0, RoundingMode.HALF_UP);
            BigDecimal erAmt = basis.multiply(ref.employerRate()).divide(HUNDRED, 0, RoundingMode.HALF_UP);
            switch (ref.programCode()) {
                case "KES" -> { kesEmp = empAmt; kesEr = erAmt; }
                case "JHT" -> { jhtEmp = empAmt; jhtEr = erAmt; }
                case "JP" -> { jpEmp = empAmt; jpEr = erAmt; }
                case "JKK" -> jkkEr = erAmt;
                case "JKM" -> jkmEr = erAmt;
                default -> { }
            }
        }
        BigDecimal empTotal = jhtEmp.add(jpEmp).add(kesEmp);
        BigDecimal erTotal = jhtEr.add(jpEr).add(kesEr).add(jkkEr).add(jkmEr);
        return new BpjsCalculationResult(empTotal, erTotal, jhtEmp, jpEmp, kesEmp, jhtEr, jpEr, kesEr, jkkEr, jkmEr);
    }
}
