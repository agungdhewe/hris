/**
 * Helper UI & HTTP terpusat untuk ESS (mobile-first):
 * - apiFetch(): auto-CSRF dari <meta>, Idempotency-Key opsional, redirect 401 -> /login
 * - showToast(): posisi top-center
 * - confirmAction(): custom dialog konfirmasi
 * - setButtonBusy(): disable + aria-busy="true" + cursor: wait
 */

const modalStack = [];

function readMeta(name) {
    const el = document.querySelector(`meta[name="${name}"]`);
    return el ? el.getAttribute('content') : null;
}

export async function apiFetch(url, options = {}) {
    const headers = new Headers(options.headers || {});
    const method = (options.method || 'GET').toUpperCase();

    if (method !== 'GET' && method !== 'HEAD') {
        const csrfToken = readMeta('_csrf');
        const csrfHeader = readMeta('_csrf_header');
        if (csrfToken && csrfHeader) {
            headers.set(csrfHeader, csrfToken);
        }
        if (options.idempotencyKey) {
            headers.set('Idempotency-Key', options.idempotencyKey);
        }
    }

    if (options.body && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
        headers.set('Content-Type', 'application/json');
    }

    const response = await fetch(url, {
        ...options,
        headers,
        credentials: 'same-origin'
    });

    if (response.status === 401) {
        window.location.assign('/login');
        throw new Error('Sesi berakhir. Mengalihkan ke halaman login.');
    }

    return response;
}

export function showToast(message, type = 'info') {
    const container = document.getElementById('toast-container');
    if (!container) {
        return;
    }
    const toast = document.createElement('div');
    toast.className = `toast alert alert-${type}`;
    toast.setAttribute('role', type === 'danger' ? 'alert' : 'status');

    const text = document.createElement('span');
    text.textContent = message;
    toast.appendChild(text);

    if (type === 'danger') {
        const closeBtn = document.createElement('button');
        closeBtn.type = 'button';
        closeBtn.className = 'toast-close';
        closeBtn.setAttribute('aria-label', 'Tutup notifikasi');
        closeBtn.textContent = '×';
        closeBtn.addEventListener('click', () => toast.remove());
        toast.appendChild(closeBtn);
    } else {
        window.setTimeout(() => toast.remove(), 4000);
    }

    container.appendChild(toast);
}

export function setButtonBusy(button, busyText = 'Memproses...') {
    if (!button) {
        return;
    }
    if (!button.dataset.originalText) {
        button.dataset.originalText = button.textContent;
    }
    button.disabled = true;
    button.setAttribute('aria-busy', 'true');
    button.textContent = busyText;
    document.body.classList.add('is-busy');
}

export function clearButtonBusy(button) {
    if (!button) {
        return;
    }
    button.disabled = false;
    button.removeAttribute('aria-busy');
    if (button.dataset.originalText) {
        button.textContent = button.dataset.originalText;
        delete button.dataset.originalText;
    }
    document.body.classList.remove('is-busy');
}

export function confirmAction({
    title = 'Konfirmasi',
    message = 'Lanjutkan aksi ini?',
    confirmText = 'Ya, Lanjutkan',
    cancelText = 'Batal',
    variant = 'primary'
} = {}) {
    return new Promise((resolve) => {
        const backdrop = document.createElement('div');
        backdrop.className = 'modal-backdrop';

        const dialog = document.createElement('div');
        dialog.className = 'modal-dialog';
        dialog.setAttribute('role', 'alertdialog');
        dialog.setAttribute('aria-modal', 'true');

        const heading = document.createElement('h2');
        heading.textContent = title;

        const body = document.createElement('p');
        body.textContent = message;

        const footer = document.createElement('div');
        footer.className = 'modal-footer';

        const cancelBtn = document.createElement('button');
        cancelBtn.type = 'button';
        cancelBtn.className = 'btn btn-outline';
        cancelBtn.textContent = cancelText;

        const confirmBtn = document.createElement('button');
        confirmBtn.type = 'button';
        confirmBtn.className = `btn btn-${variant}`;
        confirmBtn.textContent = confirmText;

        const finish = (result) => {
            const idx = modalStack.findIndex((m) => m.dialogEl === backdrop);
            if (idx >= 0) {
                modalStack.splice(idx, 1);
            }
            backdrop.remove();
            resolve(result);
        };

        cancelBtn.addEventListener('click', () => finish(false));
        confirmBtn.addEventListener('click', () => finish(true));
        footer.append(cancelBtn, confirmBtn);
        dialog.append(heading, body, footer);
        backdrop.appendChild(dialog);
        document.body.appendChild(backdrop);

        modalStack.push({ dialogEl: backdrop, onClose: () => finish(false) });
        confirmBtn.focus();
    });
}

document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape' && modalStack.length > 0) {
        event.preventDefault();
        const top = modalStack.pop();
        if (top && typeof top.onClose === 'function') {
            top.onClose();
        }
    }
});
