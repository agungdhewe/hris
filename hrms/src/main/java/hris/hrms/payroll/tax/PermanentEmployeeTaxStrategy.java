package hris.hrms.payroll.tax;

import hris.hrms.payroll.tax.TaxModels.Article17Bracket;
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
 * Kalkulasi PPh 21 Pegawai Tetap:
 * - Jan–Nov (bukan masa terakhir): TER (PP 58/2023) dengan agregasi bruto bulanan seluruh payroll_run di bulan yang sama.
 * - Desember / masa pajak terakhir (resign/PHK): Tarif progresif Pasal 17 (5%–35%) dikurangi potongan Jan–Nov.
 * - Mendukung GROSS, NETT, GROSS_UP, dan MIX.
 */
@Component
public class PermanentEmployeeTaxStrategy implements Pph21CategoryStrategy {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO = BigDecimal.ZERO;

    @Override
    public TaxCategory supportedCategory() {
        return TaxCategory.PERMANENT;
    }

    /**
     * Menghitung PPh 21 Pegawai Tetap: menggunakan Pasal 17 pada Desember atau masa pajak terakhir (resign/PHK),
     * dan TER bulanan PP 58/2023 pada masa pajak Jan–Nov.
     *
     * @param input data bruto, metode pajak ({@code GROSS}/{@code NETT}/{@code GROSS_UP}/{@code MIX}), dan riwayat YTD
     * @param table snapshot tarif TER, Pasal 17, dan PTKP
     * @return hasil perhitungan PPh 21 untuk payroll run saat ini
     */
    @Override
    public TaxCalculationResult calculate(TaxCalculationInput input, TaxTableSnapshot table) {
        // Sesuai PP 58/2023, bulan Desember atau masa kerja berakhir wajib rekalkulasi tahunan Pasal 17
        if (input.isFinalTaxPeriod() || input.periodMonth() == 12) {
            return calculateArticle17Final(input, table);
        }
        return calculateMonthlyTer(input, table);
    }

    private TaxCalculationResult calculateMonthlyTer(TaxCalculationInput input, TaxTableSnapshot table) {
        BigDecimal priorGross = nz(input.priorRunsSameMonthGross());
        BigDecimal priorTax = nz(input.priorRunsSameMonthTaxWithheld());
        BigDecimal baseCurrentGross = nz(input.currentRunTaxableGross());

        if (baseCurrentGross.compareTo(ZERO) <= 0) {
            return new TaxCalculationResult(ZERO, ZERO, ZERO, ZERO, ZERO, "TER_" + table.ptkp().terCategory());
        }

        BigDecimal grossUpAllowance = ZERO;
        BigDecimal ratePercent;
        BigDecimal totalMonthTax;

        if (input.taxMethod() == TaxMethod.GROSS_UP) {
            // Iterasi konvergen untuk menemukan tunjangan pajak TER sehingga (prior + base + allowance) * r = priorTax + allowance
            BigDecimal allowance = ZERO;
            for (int i = 0; i < 12; i++) {
                BigDecimal totalGross = priorGross.add(baseCurrentGross).add(allowance);
                BigDecimal r = findTerRate(table.terBrackets(), totalGross).divide(HUNDRED, 8, RoundingMode.HALF_UP);
                if (r.compareTo(BigDecimal.ONE) >= 0) {
                    break;
                }
                // totalTax = totalGross * r; currentTax = totalTax - priorTax; set allowance = currentTax
                BigDecimal nextAllowance = totalGross.multiply(r).subtract(priorTax).max(ZERO).setScale(0, RoundingMode.HALF_UP);
                if (nextAllowance.compareTo(allowance) == 0) {
                    break;
                }
                allowance = nextAllowance;
            }
            grossUpAllowance = allowance;
            BigDecimal finalTotalGross = priorGross.add(baseCurrentGross).add(grossUpAllowance);
            ratePercent = findTerRate(table.terBrackets(), finalTotalGross);
            totalMonthTax = finalTotalGross.multiply(ratePercent).divide(HUNDRED, 0, RoundingMode.HALF_UP);
        } else if (input.taxMethod() == TaxMethod.MIX) {
            BigDecimal grossUpPart = nz(input.currentRunTaxableGrossUpPart());
            BigDecimal allowance = ZERO;
            if (grossUpPart.compareTo(ZERO) > 0) {
                for (int i = 0; i < 12; i++) {
                    BigDecimal totalGross = priorGross.add(baseCurrentGross).add(allowance);
                    BigDecimal r = findTerRate(table.terBrackets(), totalGross).divide(HUNDRED, 8, RoundingMode.HALF_UP);
                    BigDecimal shareRatio = grossUpPart.divide(baseCurrentGross, 8, RoundingMode.HALF_UP);
                    BigDecimal fullMonthCurrentTax = totalGross.multiply(r).subtract(priorTax).max(ZERO);
                    BigDecimal nextAllowance = fullMonthCurrentTax.multiply(shareRatio).setScale(0, RoundingMode.HALF_UP);
                    if (nextAllowance.compareTo(allowance) == 0) {
                        break;
                    }
                    allowance = nextAllowance;
                }
            }
            grossUpAllowance = allowance;
            BigDecimal finalTotalGross = priorGross.add(baseCurrentGross).add(grossUpAllowance);
            ratePercent = findTerRate(table.terBrackets(), finalTotalGross);
            totalMonthTax = finalTotalGross.multiply(ratePercent).divide(HUNDRED, 0, RoundingMode.HALF_UP);
        } else {
            BigDecimal totalMonthGross = priorGross.add(baseCurrentGross);
            ratePercent = findTerRate(table.terBrackets(), totalMonthGross);
            totalMonthTax = totalMonthGross.multiply(ratePercent).divide(HUNDRED, 0, RoundingMode.HALF_UP);
        }

        // Pembulatan 0 desimal HALF_UP sesuai standar nominal IDR; kurangi pajak yang sudah dipotong di run sebelumnya pada bulan yang sama
        BigDecimal currentTax = totalMonthTax.subtract(priorTax).max(ZERO).setScale(0, RoundingMode.HALF_UP);
        return splitByMethod(input, currentTax, grossUpAllowance, ratePercent, "TER_" + table.ptkp().terCategory());
    }

    /**
     * Rekalkulasi PPh 21 masa pajak terakhir (Desember / karyawan berhenti) menggunakan tarif progresif Pasal 17 atas PKP tahunan.
     * Selisih terhadap total PPh 21 yang telah dipotong pada Jan–Nov menjadi pajak terutang pada masa terakhir.
     */
    private TaxCalculationResult calculateArticle17Final(TaxCalculationInput input, TaxTableSnapshot table) {
        BigDecimal ytdPriorGross = nz(input.ytdAnnualGrossBeforeCurrent());
        BigDecimal baseCurrentGross = nz(input.currentRunTaxableGross());
        BigDecimal deductions = nz(input.ytdAnnualDeductions());
        BigDecimal ptkpAnnual = table.ptkp().annualAmount();
        BigDecimal ytdPriorTax = nz(input.ytdTaxWithheldBeforeCurrent());

        BigDecimal grossUpAllowance = ZERO;
        BigDecimal annualTax;

        if (input.taxMethod() == TaxMethod.GROSS_UP) {
            BigDecimal allowance = ZERO;
            for (int i = 0; i < 15; i++) {
                BigDecimal annualGross = ytdPriorGross.add(baseCurrentGross).add(allowance);
                BigDecimal pkp = computeRoundedPkp(annualGross, deductions, ptkpAnnual);
                BigDecimal calcAnnualTax = computeProgressiveArticle17(table.article17Brackets(), pkp);
                BigDecimal nextAllowance = calcAnnualTax.subtract(ytdPriorTax).max(ZERO).setScale(0, RoundingMode.HALF_UP);
                if (nextAllowance.compareTo(allowance) == 0) {
                    break;
                }
                allowance = nextAllowance;
            }
            grossUpAllowance = allowance;
        } else if (input.taxMethod() == TaxMethod.MIX && baseCurrentGross.compareTo(ZERO) > 0) {
            // Pada mode MIX, hanya proporsi komponen gross-up terhadap total bruto yang di-gross-up sebagai tunjangan pajak
            BigDecimal grossUpPart = nz(input.currentRunTaxableGrossUpPart());
            BigDecimal shareRatio = grossUpPart.divide(baseCurrentGross, 8, RoundingMode.HALF_UP);
            BigDecimal allowance = ZERO;
            for (int i = 0; i < 15; i++) {
                BigDecimal annualGross = ytdPriorGross.add(baseCurrentGross).add(allowance);
                BigDecimal pkp = computeRoundedPkp(annualGross, deductions, ptkpAnnual);
                BigDecimal calcAnnualTax = computeProgressiveArticle17(table.article17Brackets(), pkp);
                BigDecimal nextAllowance = calcAnnualTax.subtract(ytdPriorTax).max(ZERO).multiply(shareRatio).setScale(0, RoundingMode.HALF_UP);
                if (nextAllowance.compareTo(allowance) == 0) {
                    break;
                }
                allowance = nextAllowance;
            }
            grossUpAllowance = allowance;
        }

        BigDecimal finalAnnualGross = ytdPriorGross.add(baseCurrentGross).add(grossUpAllowance);
        BigDecimal pkp = computeRoundedPkp(finalAnnualGross, deductions, ptkpAnnual);
        annualTax = computeProgressiveArticle17(table.article17Brackets(), pkp);
        BigDecimal currentTax = annualTax.subtract(ytdPriorTax).setScale(0, RoundingMode.HALF_UP);

        BigDecimal effectiveRate = finalAnnualGross.compareTo(ZERO) > 0
                ? annualTax.multiply(HUNDRED).divide(finalAnnualGross, 4, RoundingMode.HALF_UP)
                : ZERO;
        return splitByMethod(input, currentTax, grossUpAllowance, effectiveRate, "ARTICLE_17");
    }

    private TaxCalculationResult splitByMethod(
            TaxCalculationInput input,
            BigDecimal currentTax,
            BigDecimal grossUpAllowance,
            BigDecimal effectiveRatePercent,
            String schemeUsed
    ) {
        return switch (input.taxMethod()) {
            case GROSS -> new TaxCalculationResult(currentTax, ZERO, ZERO, currentTax, effectiveRatePercent, schemeUsed);
            case NETT -> new TaxCalculationResult(currentTax, ZERO, currentTax, ZERO, effectiveRatePercent, schemeUsed);
            case GROSS_UP -> new TaxCalculationResult(currentTax, grossUpAllowance, ZERO, currentTax, effectiveRatePercent, schemeUsed);
            case MIX -> {
                BigDecimal baseGross = nz(input.currentRunTaxableGross());
                if (baseGross.compareTo(ZERO) <= 0) {
                    yield new TaxCalculationResult(currentTax, grossUpAllowance, ZERO, currentTax, effectiveRatePercent, schemeUsed);
                }
                BigDecimal nettPart = nz(input.currentRunTaxableNettPart());
                BigDecimal employerBorne = currentTax.multiply(nettPart).divide(baseGross, 0, RoundingMode.HALF_UP);
                BigDecimal employeeDeducted = currentTax.subtract(employerBorne);
                yield new TaxCalculationResult(currentTax, grossUpAllowance, employerBorne, employeeDeducted, effectiveRatePercent, schemeUsed);
            }
        };
    }

    private static BigDecimal findTerRate(List<TerRateBracket> brackets, BigDecimal monthlyGross) {
        for (TerRateBracket b : brackets) {
            boolean aboveMin = monthlyGross.compareTo(b.minGross()) >= 0;
            boolean belowMax = b.maxGross() == null || monthlyGross.compareTo(b.maxGross()) <= 0;
            if (aboveMin && belowMax) {
                return b.ratePercent();
            }
        }
        return brackets.isEmpty() ? ZERO : brackets.getLast().ratePercent();
    }

    private static BigDecimal computeRoundedPkp(BigDecimal annualGross, BigDecimal deductions, BigDecimal ptkpAnnual) {
        BigDecimal rawPkp = annualGross.subtract(deductions).subtract(ptkpAnnual);
        if (rawPkp.compareTo(ZERO) <= 0) {
            return ZERO;
        }
        // Pembulatan PKP ke bawah kelipatan Rp 1.000 sesuai ketentuan perpajakan
        return rawPkp.divide(new BigDecimal("1000"), 0, RoundingMode.DOWN).multiply(new BigDecimal("1000"));
    }

    static BigDecimal computeProgressiveArticle17(List<Article17Bracket> brackets, BigDecimal pkp) {
        if (pkp.compareTo(ZERO) <= 0) {
            return ZERO;
        }
        BigDecimal totalTax = ZERO;
        BigDecimal prevUpper = ZERO;
        for (Article17Bracket b : brackets) {
            if (pkp.compareTo(prevUpper) <= 0) {
                break;
            }
            BigDecimal upper = b.maxPkp() != null ? b.maxPkp() : pkp;
            BigDecimal taxableInBracket = pkp.min(upper).subtract(prevUpper).max(ZERO);
            totalTax = totalTax.add(taxableInBracket.multiply(b.ratePercent()).divide(HUNDRED, 4, RoundingMode.HALF_UP));
            prevUpper = upper;
        }
        return totalTax.setScale(0, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal val) {
        return val != null ? val : ZERO;
    }
}
