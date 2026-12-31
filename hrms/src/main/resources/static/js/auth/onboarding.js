/**
 * Pengelola halaman aktivasi akun karyawan baru melalui token undangan (/onboarding).
 */

import {
    apiFetch, clearButtonBusy, setButtonBusy, showToast, validateFormInline
} from '../core/ui.js';
import { bindPasswordChecklist } from './password-policy.js';

const params = new URLSearchParams(window.location.search);
const token = params.get('token') || '';
const subtitleEl = document.getElementById('onboarding-subtitle');
const formEl = document.getElementById('onboarding-form');
const emailEl = document.getElementById('onboarding-email');
const passwordEl = document.getElementById('onboarding-password');
const checklistEl = document.getElementById('password-checklist');
const submitBtn = document.getElementById('onboarding-submit');

const isPasswordValid = bindPasswordChecklist(passwordEl, checklistEl);

async function init() {
    if (!token) {
        subtitleEl.textContent = 'Token undangan tidak ditemukan.';
        return;
    }
    const resp = await apiFetch(`/api/v1/public/onboarding/validate?token=${encodeURIComponent(token)}`);
    const data = await resp.json();
    if (!data.valid) {
        subtitleEl.textContent = data.message || 'Tautan undangan tidak berlaku.';
        return;
    }
    subtitleEl.textContent = `Aktivasi akun untuk peran ${data.roleCode}.`;
    emailEl.value = data.email || '';
    formEl.hidden = false;
}

formEl.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (!validateFormInline(formEl, ({ setError }) => {
        if (!isPasswordValid()) {
            setError(passwordEl, 'Password belum memenuhi seluruh syarat keamanan di bawah.');
        }
    })) {
        return;
    }
    setButtonBusy(submitBtn, 'Mengaktifkan...');
    try {
        const resp = await apiFetch('/api/v1/public/onboarding/complete', {
            method: 'POST',
            idempotencyKey: crypto.randomUUID(),
            body: JSON.stringify({
                token,
                username: document.getElementById('onboarding-username').value.trim(),
                password: passwordEl.value
            })
        });
        const data = await resp.json();
        if (!resp.ok) {
            showToast(data.message || 'Aktivasi akun gagal.', 'danger');
            clearButtonBusy(submitBtn);
            return;
        }
        window.location.assign(data.redirectUrl || '/login?onboarded=success');
    } catch {
        showToast('Koneksi bermasalah. Silakan coba lagi.', 'danger');
        clearButtonBusy(submitBtn);
    }
});

init();
