/**
 * Validasi strong password real-time di frontend (disinkronkan dengan PasswordPolicyValidator backend).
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
