/**
 * Validasi strong password real-time di frontend (disinkronkan dengan PasswordPolicyValidator backend).
 */
/**
 * Mengevaluasi kekuatan password terhadap kebijakan keamanan HRIS (huruf kecil, besar, angka, simbol, tanpa spasi).
 *
 * @param {string} password Nilai password yang diuji.
 * @param {number} [minLength=8] Panjang minimal (8 untuk standar, 12 untuk Admin/Payroll).
 * @returns {{ length: boolean, lower: boolean, upper: boolean, digit: boolean, symbol: boolean, nospace: boolean }} Hasil per aturan.
 */
export function evaluatePasswordPolicy(password, minLength = 8) {
    const val = password || '';
    return {
        length: val.length >= minLength,
        lower: /[a-z]/.test(val),
        upper: /[A-Z]/.test(val),
        digit: /[0-9]/.test(val),
        symbol: /[^A-Za-z0-9\s]/.test(val),
        nospace: val.length > 0 && !/\s/.test(val)
    };
}

/**
 * Mengikat input password dengan daftar indikator checklist secara real-time.
 *
 * @param {HTMLInputElement} inputEl Elemen input password baru.
 * @param {HTMLElement} listEl Elemen daftar checklist aturan password.
 * @param {number} [minLength=8] Panjang minimal karakter yang disyaratkan.
 * @returns {() => boolean} Fungsi validator yang mengembalikan true jika seluruh aturan terpenuhi.
 */
export function bindPasswordChecklist(inputEl, listEl, minLength = 8) {
    const update = () => {
        const result = evaluatePasswordPolicy(inputEl.value, minLength);
        for (const [rule, passed] of Object.entries(result)) {
            const item = listEl.querySelector(`[data-rule="${rule}"]`);
            if (item) {
                item.classList.toggle('is-valid', passed);
            }
        }
        return Object.values(result).every(Boolean);
    };
    inputEl.addEventListener('input', update);
    return update;
}
