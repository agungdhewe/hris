/**
 * Modul Halaman Profil Saya (ui-shell-standards.md §3):
 * - Ringkasan akun & perusahaan aktif
 * - Upload foto profil (maks 2 MB, JPEG/PNG/WebP) & preview dialog
 * - Switch Light / Dark Mode
 * - Ganti password dengan validasi inline & aturan panjang per role
 * - Aktivasi MFA TOTP & Logout terkonfirmasi
 */

import {
    apiFetch, clearButtonBusy, closeTopModal, confirmAction, pushModal,
    setButtonBusy, setFieldError, showToast, validateFormInline
} from '../core/ui.js';
import { applyBadge, getInitials } from '../core/format.js';
import { initTheme } from '../core/theme.js';
import { bindPasswordChecklist } from '../auth/password-policy.js';

const MAX_PHOTO_BYTES = 2 * 1024 * 1024;
const ALLOWED_PHOTO_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp']);
const PRIVILEGED_ROLES = new Set(['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER']);

/**
 * Merender avatar profil pada halaman Profil Saya dan mengaktifkan interaksi klik/keyboard
 * untuk pratinjau ukuran besar apabila user sudah memiliki foto profil.
 *
 * @param {HTMLElement|null} avatarEl Elemen avatar target.
 * @param {string} fullName Nama lengkap user.
 * @param {boolean} hasPhoto True jika user memiliki foto profil di RustFS.
 * @param {string|number} [cacheBust=''] Parameter cache-busting setelah upload foto baru.
 */
function renderProfileAvatar(avatarEl, fullName, hasPhoto, cacheBust = '') {
    if (!avatarEl) {
        return;
    }
    const initials = getInitials(fullName);
    avatarEl.replaceChildren();
    avatarEl.classList.toggle('is-clickable', Boolean(hasPhoto));
    if (hasPhoto) {
        avatarEl.setAttribute('role', 'button');
        avatarEl.setAttribute('tabindex', '0');
        avatarEl.setAttribute('aria-label', 'Lihat foto profil ukuran besar');
        avatarEl.setAttribute('title', 'Klik untuk memperbesar foto');

        const img = document.createElement('img');
        img.className = 'avatar-img';
        img.alt = fullName || 'Foto profil';
        img.src = cacheBust ? `/api/v1/profile/photo?t=${cacheBust}` : '/api/v1/profile/photo';
        img.addEventListener('error', () => {
            avatarEl.classList.remove('is-clickable');
            avatarEl.removeAttribute('role');
            avatarEl.removeAttribute('tabindex');
            avatarEl.removeAttribute('aria-label');
            avatarEl.removeAttribute('title');
            avatarEl.textContent = initials;
        }, { once: true });
        avatarEl.appendChild(img);
    } else {
        avatarEl.removeAttribute('role');
        avatarEl.removeAttribute('tabindex');
        avatarEl.removeAttribute('aria-label');
        avatarEl.removeAttribute('title');
        avatarEl.textContent = initials;
    }
}

function openPhotoPreview(fullName, photoSrc) {
    const backdrop = document.createElement('div');
    backdrop.className = 'modal-backdrop is-fullscreen-mobile';

    const dialog = document.createElement('div');
    dialog.className = 'modal-dialog photo-preview-dialog';
    dialog.setAttribute('role', 'dialog');
    dialog.setAttribute('aria-modal', 'true');
    dialog.setAttribute('aria-label', `Foto profil ${fullName || ''}`.trim());

    const header = document.createElement('div');
    header.className = 'modal-header';

    const title = document.createElement('h2');
    title.textContent = fullName || 'Foto Profil';

    const closeBtn = document.createElement('button');
    closeBtn.type = 'button';
    closeBtn.className = 'modal-close';
    closeBtn.setAttribute('aria-label', 'Tutup pratinjau foto');
    closeBtn.textContent = '×';
    closeBtn.addEventListener('click', () => closeTopModal());

    header.append(title, closeBtn);

    const body = document.createElement('div');
    body.className = 'photo-preview-body';

    const img = document.createElement('img');
    img.className = 'photo-preview-img';
    img.src = photoSrc;
    img.alt = fullName || 'Foto profil';

    body.appendChild(img);
    dialog.append(header, body);
    backdrop.appendChild(dialog);

    backdrop.addEventListener('click', (e) => {
        if (e.target === backdrop) {
            closeTopModal();
        }
    });

    document.body.appendChild(backdrop);
    pushModal(backdrop);
}

function updateThemeLabel(labelEl) {
    if (!labelEl) {
        return;
    }
    const isDark = document.documentElement.getAttribute('data-theme') === 'dark';
    labelEl.textContent = isDark ? 'Mode Gelap aktif' : 'Mode Terang aktif';
}

/**
 * Memuat halaman self-service Profil Saya.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu profile.
 * @param {object} uiContext Konteks sesi aktif.
 */
export async function mountProfile(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    initTheme();
    const themeLabelEl = containerEl.querySelector('[data-slot="theme-label"]');
    const themeBtn = containerEl.querySelector('[data-action="toggle-theme"]');
    updateThemeLabel(themeLabelEl);
    if (themeBtn) {
        themeBtn.addEventListener('click', () => {
            window.setTimeout(() => updateThemeLabel(themeLabelEl), 0);
        });
    }

    const csrfMeta = document.querySelector('meta[name="_csrf"]');
    const logoutForm = containerEl.querySelector('[data-form="logout"]');
    const logoutCsrfInput = containerEl.querySelector('[data-slot="logout-csrf"]');
    if (csrfMeta && logoutCsrfInput) {
        logoutCsrfInput.value = csrfMeta.getAttribute('content') || '';
    }
    if (logoutForm) {
        logoutForm.addEventListener('submit', async (e) => {
            e.preventDefault();
            const ok = await confirmAction({
                title: 'Logout dari HRMS?',
                message: 'Sesi aktif Anda akan diakhiri.',
                confirmText: 'Keluar',
                variant: 'danger'
            });
            if (ok) {
                logoutForm.submit();
            }
        });
    }

    const avatarEl = containerEl.querySelector('[data-slot="profile-avatar"]');
    const mfaDescEl = containerEl.querySelector('[data-slot="mfa-desc"]');
    const mfaStartWrap = containerEl.querySelector('[data-slot="mfa-start-wrap"]');
    const mfaEnrollPanel = containerEl.querySelector('[data-slot="mfa-enroll-panel"]');
    const mfaQrEl = containerEl.querySelector('[data-slot="mfa-qr"]');
    const mfaSecretEl = containerEl.querySelector('[data-slot="mfa-secret"]');

    let currentProfile = null;
    let isPasswordValid = () => false;

    const handleAvatarActivate = () => {
        if (!currentProfile?.hasProfilePhoto) {
            return;
        }
        const imgEl = avatarEl?.querySelector('img');
        if (imgEl && imgEl.src) {
            openPhotoPreview(currentProfile.fullName, imgEl.src);
        }
    };

    if (avatarEl) {
        avatarEl.addEventListener('click', handleAvatarActivate);
        avatarEl.addEventListener('keydown', (e) => {
            if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                handleAvatarActivate();
            }
        });
    }

    async function loadProfile() {
        const companyParam = uiContext?.activeCompanyId ? `?companyId=${uiContext.activeCompanyId}` : '';
        const resp = await apiFetch(`/api/v1/profile${companyParam}`);
        if (!resp.ok) {
            showToast('Gagal memuat data profil.', 'danger');
            return;
        }
        currentProfile = await resp.json();

        containerEl.querySelector('[data-field="fullName"]').textContent = currentProfile.fullName || '-';
        containerEl.querySelector('[data-field="username"]').textContent = currentProfile.username || '-';
        containerEl.querySelector('[data-field="email"]').textContent = currentProfile.email || '-';
        containerEl.querySelector('[data-field="rolesLabel"]').textContent =
            Array.isArray(currentProfile.roles) && currentProfile.roles.length > 0
                ? currentProfile.roles.join(', ')
                : '-';
        containerEl.querySelector('[data-field="activeCompanyName"]').textContent =
            currentProfile.activeCompanyName || '-';

        const mfaBadge = containerEl.querySelector('[data-field="mfaStatusLabel"]');
        const mfaLabel = currentProfile.mfaEnabled ? 'AKTIF' : 'BELUM AKTIF';
        mfaBadge.textContent = mfaLabel;
        applyBadge(mfaBadge, currentProfile.mfaEnabled ? 'ACTIVE' : 'PENDING');

        renderProfileAvatar(avatarEl, currentProfile.fullName, currentProfile.hasProfilePhoto, Date.now());

        if (currentProfile.mfaEnabled) {
            mfaDescEl.textContent = 'Autentikasi dua faktor (TOTP) sudah aktif pada akun Anda.';
            mfaStartWrap.hidden = true;
            mfaEnrollPanel.hidden = true;
        } else {
            mfaDescEl.textContent = 'Aktifkan MFA menggunakan aplikasi authenticator (Google Authenticator / Authy).';
            mfaStartWrap.hidden = false;
        }

        const roles = Array.isArray(currentProfile.roles) ? currentProfile.roles : [];
        const minLen = roles.some((r) => PRIVILEGED_ROLES.has(r)) ? 12 : 8;
        const lenRuleEl = containerEl.querySelector('[data-slot="pw-len-rule"]');
        if (lenRuleEl) {
            lenRuleEl.textContent = `Minimal ${minLen} karakter`;
        }
        const pwForm = containerEl.querySelector('[data-form="change-password"]');
        const checklistEl = containerEl.querySelector('[data-slot="password-checklist"]');
        isPasswordValid = bindPasswordChecklist(pwForm.elements.newPassword, checklistEl, minLen);
    }

    // Upload Foto Profil dengan validasi inline
    const photoForm = containerEl.querySelector('[data-form="photo"]');
    const photoBtn = containerEl.querySelector('[data-action="upload-photo"]');
    photoForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const fileInput = photoForm.elements.file;
        const file = fileInput.files?.[0];
        if (!validateFormInline(photoForm, ({ setError }) => {
            if (!file) {
                setError(fileInput, 'Pilih file foto terlebih dahulu.');
            } else if (file.size > MAX_PHOTO_BYTES) {
                setError(fileInput, 'Ukuran foto maksimal 2 MB.');
            } else if (file.type && !ALLOWED_PHOTO_TYPES.has(file.type)) {
                setError(fileInput, 'Format foto harus JPEG, PNG, atau WebP.');
            }
        })) {
            return;
        }

        const body = new FormData();
        body.append('file', file);
        setButtonBusy(photoBtn, 'Mengunggah...');
        try {
            const resp = await apiFetch('/api/v1/profile/photo', {
                method: 'POST',
                idempotencyKey: crypto.randomUUID(),
                body
            });
            if (!resp.ok) {
                const err = await resp.json().catch(() => ({}));
                showToast(err.message || 'Gagal mengunggah foto profil.', 'danger');
                return;
            }
            photoForm.reset();
            showToast('Foto profil berhasil diperbarui.', 'success');
            window.dispatchEvent(new CustomEvent('hris:profile-photo-updated'));
            await loadProfile();
        } finally {
            clearButtonBusy(photoBtn);
        }
    });

    // Ganti Password dengan validasi inline & fokus field error pertama
    const pwForm = containerEl.querySelector('[data-form="change-password"]');
    const pwBtn = containerEl.querySelector('[data-action="save-password"]');
    pwForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const curInput = pwForm.elements.currentPassword;
        const newInput = pwForm.elements.newPassword;
        const confirmInput = pwForm.elements.confirmPassword;

        if (!validateFormInline(pwForm, ({ setError }) => {
            if (!isPasswordValid()) {
                setError(newInput, 'Password baru belum memenuhi seluruh syarat keamanan.');
            }
            if (confirmInput.value && newInput.value !== confirmInput.value) {
                setError(confirmInput, 'Konfirmasi password tidak cocok.');
            }
        })) {
            return;
        }

        setButtonBusy(pwBtn, 'Menyimpan...');
        try {
            const resp = await apiFetch('/api/v1/profile/change-password', {
                method: 'POST',
                idempotencyKey: crypto.randomUUID(),
                body: JSON.stringify({
                    currentPassword: curInput.value,
                    newPassword: newInput.value,
                    confirmPassword: confirmInput.value
                })
            });
            const data = await resp.json().catch(() => ({}));
            if (!resp.ok) {
                setFieldError(curInput, data.message || 'Gagal memperbarui password.');
                curInput.focus();
                showToast(data.message || 'Gagal memperbarui password.', 'danger');
                return;
            }
            pwForm.reset();
            isPasswordValid();
            showToast(data.message || 'Password berhasil diperbarui.', 'success');
        } finally {
            clearButtonBusy(pwBtn);
        }
    });

    // Aktivasi MFA
    const startMfaBtn = containerEl.querySelector('[data-action="start-mfa"]');
    startMfaBtn.addEventListener('click', async () => {
        setButtonBusy(startMfaBtn, 'Menyiapkan...');
        try {
            const resp = await apiFetch('/api/v1/profile/mfa/enroll/init', { method: 'POST' });
            if (!resp.ok) {
                showToast('Gagal memulai aktivasi MFA.', 'danger');
                return;
            }
            const data = await resp.json();
            mfaQrEl.src = data.qrDataUri;
            mfaSecretEl.value = data.secretBase32 || '';
            mfaStartWrap.hidden = true;
            mfaEnrollPanel.hidden = false;
            containerEl.querySelector('[data-form="mfa-confirm"]').elements.code.focus();
        } finally {
            clearButtonBusy(startMfaBtn);
        }
    });

    const mfaConfirmForm = containerEl.querySelector('[data-form="mfa-confirm"]');
    const mfaConfirmBtn = containerEl.querySelector('[data-action="confirm-mfa"]');
    mfaConfirmForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const codeInput = mfaConfirmForm.elements.code;
        if (!validateFormInline(mfaConfirmForm, ({ setError }) => {
            if (!/^[0-9]{6}$/.test(codeInput.value.trim())) {
                setError(codeInput, 'Masukkan 6 digit angka OTP.');
            }
        })) {
            return;
        }
        setButtonBusy(mfaConfirmBtn, 'Memverifikasi...');
        try {
            const resp = await apiFetch('/api/v1/profile/mfa/enroll/confirm', {
                method: 'POST',
                body: JSON.stringify({ code: codeInput.value.trim() })
            });
            const data = await resp.json().catch(() => ({}));
            if (!resp.ok) {
                setFieldError(codeInput, data.message || 'Kode OTP tidak valid.');
                codeInput.focus();
                showToast(data.message || 'Kode OTP tidak valid.', 'danger');
                return;
            }
            showToast('MFA berhasil diaktifkan.', 'success');
            await loadProfile();
        } finally {
            clearButtonBusy(mfaConfirmBtn);
        }
    });

    await loadProfile();
}
