/**
 * Pengelola halaman setup MFA wajib (enroll) dan verifikasi kode OTP 6 digit (verify).
 */

import {
    apiFetch, clearButtonBusy, setButtonBusy, setFieldError, showToast, validateFormInline
} from '../core/ui.js';

const cardEl = document.querySelector('[data-mfa-mode]');
const mode = cardEl ? cardEl.dataset.mfaMode : 'verify';
const formEl = document.getElementById('mfa-form');
const codeEl = document.getElementById('mfa-code');
const submitBtn = document.getElementById('mfa-submit');

async function initEnrollment() {
    if (mode !== 'enroll') {
        return;
    }
    const resp = await apiFetch('/api/v1/auth/mfa/enroll/init', { method: 'POST' });
    if (!resp.ok) {
        showToast('Gagal memulai setup MFA.', 'danger');
        return;
    }
    const data = await resp.json();
    const qrEl = document.getElementById('mfa-qr');
    if (qrEl && data.qrDataUri) {
        qrEl.src = data.qrDataUri;
        qrEl.hidden = false;
    }
    document.getElementById('mfa-secret').value = data.secretBase32 || '';
    document.getElementById('mfa-uri').value = data.otpauthUri || '';
}

formEl.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (!validateFormInline(formEl, ({ setError }) => {
        if (!/^[0-9]{6}$/.test(codeEl.value.trim())) {
            setError(codeEl, 'Masukkan 6 digit angka OTP dari aplikasi authenticator.');
        }
    })) {
        return;
    }
    const endpoint = mode === 'enroll' ? '/api/v1/auth/mfa/enroll/confirm' : '/api/v1/auth/mfa/verify';
    setButtonBusy(submitBtn, 'Memverifikasi...');
    try {
        const resp = await apiFetch(endpoint, {
            method: 'POST',
            body: JSON.stringify({ code: codeEl.value.trim() })
        });
        const data = await resp.json();
        if (!resp.ok) {
            setFieldError(codeEl, data.message || 'Kode OTP tidak valid.');
            codeEl.focus();
            showToast(data.message || 'Kode OTP tidak valid.', 'danger');
            clearButtonBusy(submitBtn);
            return;
        }
        window.location.assign(data.redirectUrl || '/');
    } catch {
        showToast('Koneksi bermasalah. Silakan coba lagi.', 'danger');
        clearButtonBusy(submitBtn);
    }
});

initEnrollment();
