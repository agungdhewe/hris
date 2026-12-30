import { apiFetch, clearButtonBusy, setButtonBusy, showToast } from '../core/ui.js';
import { bindPasswordChecklist } from './password-policy.js';

const params = new URLSearchParams(window.location.search);
const token = params.get('token') || '';
const formEl = document.getElementById('reset-form');
const passwordEl = document.getElementById('reset-password');
const checklistEl = document.getElementById('password-checklist');
const submitBtn = document.getElementById('reset-submit');

const isPasswordValid = bindPasswordChecklist(passwordEl, checklistEl);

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
    if (!token) {
        showToast('Token reset tidak ditemukan.', 'danger');
        return;
    }
    if (!isPasswordValid()) {
        showToast('Password belum memenuhi syarat keamanan.', 'danger');
        return;
    }
    setButtonBusy(submitBtn, 'Menyimpan...');
    try {
        const resp = await apiFetch('/api/v1/public/password-reset/confirm', {
            method: 'POST',
            idempotencyKey: safeRandomUuid(),
            body: JSON.stringify({
                token,
                newPassword: passwordEl.value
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
