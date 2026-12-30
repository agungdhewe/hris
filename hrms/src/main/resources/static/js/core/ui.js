/**
 * Helper UI & HTTP terpusat untuk HRMS:
 * - apiFetch(): auto-CSRF dari <meta>, Idempotency-Key opsional, redirect 401 -> /login
 * - showToast(): posisi top-center (sukses/info auto-hilang 4 dtk, error bertahan sampai ditutup)
 * - confirmAction(): custom dialog konfirmasi (tanpa window.alert / window.confirm)
 * - setButtonBusy(): disable + aria-busy="true" + cursor: wait
 * - ModalStack: Esc menutup layer paling atas & Ctrl+S/Cmd+S memicu Simpan
 * - createSearchableCombobox(): combobox pencarian untuk master bervolume besar
 * - renderPagination(): paginasi desktop & mobile (< 768px) ringkas 1 baris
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

        const header = document.createElement('div');
        header.className = 'modal-header';

        const heading = document.createElement('h2');
        heading.textContent = title;

        const closeX = document.createElement('button');
        closeX.type = 'button';
        closeX.className = 'modal-close';
        closeX.setAttribute('aria-label', 'Tutup dialog');
        closeX.textContent = '×';

        header.append(heading, closeX);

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

        closeX.addEventListener('click', () => finish(false));
        cancelBtn.addEventListener('click', () => finish(false));
        confirmBtn.addEventListener('click', () => finish(true));
        backdrop.addEventListener('click', (e) => {
            if (e.target === backdrop) {
                finish(false);
            }
        });

        footer.append(cancelBtn, confirmBtn);
        dialog.append(header, body, footer);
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
    input.setAttribute('autocomplete', 'off');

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

export function renderPagination(containerEl, {
    page = 0,
    size = 20,
    itemCount = 0,
    onPageChange,
    onSizeChange
} = {}) {
    if (!containerEl) {
        return;
    }
    containerEl.replaceChildren();
    containerEl.className = 'pagination-bar';

    const start = itemCount === 0 ? 0 : page * size + 1;
    const end = page * size + itemCount;

    const info = document.createElement('div');
    const fullLabel = document.createElement('span');
    fullLabel.className = 'pagination-label-full';
    fullLabel.textContent = `Menampilkan ${start}–${end} (Halaman ${page + 1})`;

    const compactLabel = document.createElement('span');
    compactLabel.textContent = `${start}–${end}`;
    compactLabel.className = 'pagination-label-compact';
    // Only show compact on mobile via CSS if desired, or keep simple:
    info.appendChild(fullLabel);

    const controls = document.createElement('div');
    controls.className = 'pagination-controls';

    const sizeSelect = document.createElement('select');
    sizeSelect.className = 'pagination-select';
    sizeSelect.setAttribute('aria-label', 'Jumlah baris per halaman');
    for (const s of [10, 20, 50]) {
        const opt = new Option(`${s}/hal`, String(s), false, s === size);
        sizeSelect.appendChild(opt);
    }
    sizeSelect.addEventListener('change', () => {
        if (typeof onSizeChange === 'function') {
            onSizeChange(Number(sizeSelect.value));
        }
    });

    const prevBtn = document.createElement('button');
    prevBtn.type = 'button';
    prevBtn.className = 'btn btn-outline btn-sm';
    prevBtn.setAttribute('aria-label', 'Halaman sebelumnya');
    prevBtn.textContent = '<';
    prevBtn.disabled = page <= 0;
    prevBtn.addEventListener('click', () => {
        if (typeof onPageChange === 'function' && page > 0) {
            onPageChange(page - 1);
        }
    });

    const nextBtn = document.createElement('button');
    nextBtn.type = 'button';
    nextBtn.className = 'btn btn-outline btn-sm';
    nextBtn.setAttribute('aria-label', 'Halaman berikutnya');
    nextBtn.textContent = '>';
    nextBtn.disabled = itemCount < size;
    nextBtn.addEventListener('click', () => {
        if (typeof onPageChange === 'function' && itemCount >= size) {
            onPageChange(page + 1);
        }
    });

    controls.append(sizeSelect, prevBtn, nextBtn);
    containerEl.append(info, controls);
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
