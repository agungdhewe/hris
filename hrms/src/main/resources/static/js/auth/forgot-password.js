/**
 * Pengelola halaman permintaan tautan reset password (/forgot-password).
 */

import { apiFetch, clearButtonBusy, setButtonBusy, showToast, validateFormInline } from '../core/ui.js';

const formEl = document.getElementById('forgot-form');
const submitBtn = document.getElementById('forgot-submit');
const resultEl = document.getElementById('forgot-result');

formEl.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (!validateFormInline(formEl)) {
        return;
    }
    setButtonBusy(submitBtn, 'Mengirim...');
    try {
        const tenantInput = document.getElementById('forgot-tenant');
        const resp = await apiFetch('/api/v1/public/password-reset/request', {
            method: 'POST',
            body: JSON.stringify({
                tenantCode: tenantInput ? tenantInput.value.trim() : '',
                identifier: document.getElementById('forgot-identifier').value.trim()
            })
        });
        const data = await resp.json();
        if (!resp.ok) {
            showToast(data.message || 'Permintaan gagal diproses.', 'danger');
            return;
        }
        resultEl.textContent = data.message;
        resultEl.hidden = false;
    } catch {
        showToast('Koneksi bermasalah. Silakan coba lagi.', 'danger');
    } finally {
        clearButtonBusy(submitBtn);
    }
});
