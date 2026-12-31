/**
 * Pengelola halaman Reset Password publik (/reset-password).
 * Memvalidasi kebijakan password, kecocokan confirmPassword secara inline, dan mengirim token + Idempotency-Key.
 */

import { apiFetch, clearButtonBusy, setButtonBusy, showToast } from '../core/ui.js';
import { bindPasswordChecklist } from './password-policy.js';

const params = new URLSearchParams(window.location.search);
const token = params.get('token') || '';
const formEl = document.getElementById('reset-form');
const passwordEl = document.getElementById('reset-password');
const confirmEl = document.getElementById('confirmPassword');
const confirmErrorEl = document.getElementById('confirm-password-error');
const checklistEl = document.getElementById('password-checklist');
const submitBtn = document.getElementById('reset-submit');

const isPasswordValid = bindPasswordChecklist(passwordEl, checklistEl);

function clearConfirmError() {
    if (confirmEl) {
        confirmEl.classList.remove('is-invalid');
        confirmEl.removeAttribute('aria-invalid');
    }
    if (confirmErrorEl) {
        confirmErrorEl.textContent = '';
        confirmErrorEl.hidden = true;
    }
}

passwordEl.addEventListener('input', () => {
    passwordEl.classList.remove('is-invalid');
    clearConfirmError();
});

confirmEl.addEventListener('input', clearConfirmError);

function safeRandomUuid() {
    if (window.crypto && typeof window.crypto.randomUUID === 'function') {
        return window.crypto.randomUUID();
    }
    const bytes = new Uint8Array(16);
    window.crypto.getRandomValues(bytes);
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

formEl.addEventListener('submit', async (event) => {
    event.preventDefault();
    clearConfirmError();

    if (!token) {
        showToast('Token reset tidak ditemukan.', 'danger');
        return;
    }
    if (!isPasswordValid()) {
        passwordEl.classList.add('is-invalid');
        passwordEl.focus();
        showToast('Password belum memenuhi syarat keamanan.', 'danger');
        return;
    }
    // Validasi kecocokan confirmPassword di frontend agar pengguna langsung mendapat umpan balik sebelum request.
    if (confirmEl.value !== passwordEl.value) {
        confirmEl.classList.add('is-invalid');
        confirmEl.setAttribute('aria-invalid', 'true');
        confirmErrorEl.textContent = 'Konfirmasi password tidak cocok dengan password baru.';
        confirmErrorEl.hidden = false;
        confirmEl.focus();
        return;
    }

    setButtonBusy(submitBtn, 'Menyimpan...');
    try {
        const resp = await apiFetch('/api/v1/public/password-reset/confirm', {
            method: 'POST',
            idempotencyKey: safeRandomUuid(),
            body: JSON.stringify({
                token,
                newPassword: passwordEl.value,
                confirmPassword: confirmEl.value
            })
        });
        const data = await resp.json();
        if (!resp.ok) {
            showToast(data.message || 'Gagal mengatur ulang password.', 'danger');
            clearButtonBusy(submitBtn);
            return;
        }
        window.location.assign('/login?reset=success');
    } catch (err) {
        showToast('Koneksi bermasalah. Silakan coba lagi.', 'danger');
        clearButtonBusy(submitBtn);
    }
});
