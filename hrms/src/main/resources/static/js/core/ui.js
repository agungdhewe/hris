/**
 * Helper UI & HTTP terpusat untuk HRMS:
 * - apiFetch(): auto-CSRF dari <meta>, Idempotency-Key opsional, redirect 401 -> /login
 * - showToast(): posisi top-center (sukses auto-hilang 4 dtk, error bertahan sampai ditutup)
 * - confirmAction(): custom dialog konfirmasi (tanpa window.alert / window.confirm)
 * - setButtonBusy(): disable + aria-busy="true" + cursor: wait
 * - ModalStack: Esc menutup layer paling atas & Ctrl+S/Cmd+S memicu Simpan
 * - createSearchableCombobox(): combobox pencarian untuk master bervolume besar
 */

const modalStack = [];
let openComboboxDropdown = null;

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

export function pushModal(dialogEl, options = {}) {
    const triggerEl = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    modalStack.push({ dialogEl, triggerEl, ...options });
}

export async function closeTopModal() {
    const top = modalStack[modalStack.length - 1];
    if (!top) {
        return false;
    }
    if (typeof top.isDirty === 'function' && top.isDirty()) {
        const discard = await confirmAction({
            title: 'Buang perubahan?',
            message: 'Perubahan yang belum disimpan akan hilang.',
            confirmText: 'Buang',
            variant: 'danger'
        });
        if (!discard) {
            return false;
        }
    }
    modalStack.pop();
    if (typeof top.onClose === 'function') {
        top.onClose();
    } else {
        top.dialogEl.remove();
    }
    if (top.triggerEl && document.contains(top.triggerEl)) {
        top.triggerEl.focus();
    }
    return true;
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
        backdrop.addEventListener('click', (e) => {
            if (e.target === backdrop) {
                finish(false);
            }
        });

        footer.append(cancelBtn, confirmBtn);
        dialog.append(heading, body, footer);
        backdrop.appendChild(dialog);
        document.body.appendChild(backdrop);

        pushModal(backdrop, { onClose: () => finish(false) });
        confirmBtn.focus();
    });
}

export function createSearchableCombobox(containerEl, { options = [], placeholder = 'Cari...', onSelect } = {}) {
    containerEl.replaceChildren();
    containerEl.classList.add('combobox');

    const input = document.createElement('input');
    input.type = 'text';
    input.className = 'combobox-input';
    input.placeholder = placeholder;
    input.setAttribute('role', 'combobox');
    input.setAttribute('aria-expanded', 'false');

    const list = document.createElement('ul');
    list.className = 'combobox-list';
    list.hidden = true;
    list.setAttribute('role', 'listbox');

    const renderOptions = (query = '') => {
        list.replaceChildren();
        const q = query.trim().toLowerCase();
        const filtered = options.filter((opt) => String(opt.label).toLowerCase().includes(q));
        for (const opt of filtered) {
            const item = document.createElement('li');
            item.className = 'combobox-option';
            item.setAttribute('role', 'option');
            item.textContent = opt.label;
            item.addEventListener('mousedown', (e) => {
                e.preventDefault();
                input.value = opt.label;
                input.dataset.selectedValue = String(opt.value);
                closeList();
                if (typeof onSelect === 'function') {
                    onSelect(opt);
                }
            });
            list.appendChild(item);
        }
        list.hidden = filtered.length === 0;
        input.setAttribute('aria-expanded', String(!list.hidden));
        openComboboxDropdown = list.hidden ? null : closeList;
    };

    const closeList = () => {
        list.hidden = true;
        input.setAttribute('aria-expanded', 'false');
        if (openComboboxDropdown === closeList) {
            openComboboxDropdown = null;
        }
    };

    input.addEventListener('focus', () => renderOptions(input.value));
    input.addEventListener('input', () => renderOptions(input.value));
    input.addEventListener('blur', () => window.setTimeout(closeList, 120));

    containerEl.append(input, list);
    return { input, closeList };
}

document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') {
        if (openComboboxDropdown) {
            event.preventDefault();
            openComboboxDropdown();
            return;
        }
        if (modalStack.length > 0) {
            event.preventDefault();
            closeTopModal();
        }
    }

    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 's') {
        const top = modalStack[modalStack.length - 1];
        if (top && typeof top.onSave === 'function') {
            event.preventDefault();
            if (!top.saveButton || (!top.saveButton.disabled && top.saveButton.getAttribute('aria-busy') !== 'true')) {
                top.onSave();
            }
        }
    }
});
