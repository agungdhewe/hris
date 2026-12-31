/**
 * Helper rendering template HTML modular (<template data-tpl="...">) secara aman.
 * Menggunakan textContent (bukan innerHTML) untuk mencegah XSS dari data API.
 */

import { applyBadge } from './format.js';

/**
 * Mengkloning elemen <template> dan mengisi setiap [data-field] memakai textContent.
 * Jika target memiliki class .badge, warna semantik diterapkan otomatis.
 *
 * @param {HTMLTemplateElement} templateEl Elemen template sumber.
 * @param {Record<string, unknown>} [data={}] Peta data field yang akan dirender.
 * @returns {DocumentFragment} Fragmen DOM siap tempel yang aman dari XSS.
 */
export function renderTemplate(templateEl, data = {}) {
    const fragment = templateEl.content.cloneNode(true);
    for (const [key, value] of Object.entries(data)) {
        const targets = fragment.querySelectorAll(`[data-field="${key}"]`);
        targets.forEach((target) => {
            const text = value ?? '';
            // Gunakan textContent agar karakter HTML dari input user/API tidak dieksekusi sebagai markup.
            target.textContent = text;
            if (target.classList.contains('badge')) {
                applyBadge(target, text);
            }
        });
    }
    return fragment;
}

/**
 * Merender daftar baris ke container menggunakan DocumentFragment untuk meminimalkan reflow DOM.
 * Menampilkan baris kosong ramah (beserta aksi opsional seperti Reset Filter) jika array data kosong.
 *
 * @param {HTMLElement} containerEl Elemen tbody/container tujuan.
 * @param {HTMLTemplateElement} templateEl Template baris.
 * @param {Array<object>} [items=[]] Daftar item data.
 * @param {(item: object) => object} [mapFn=(item) => item] Transformasi item sebelum dirender.
 * @param {{ emptyTitle?: string, emptyMessage?: string, actionLabel?: string, onAction?: () => void }} [emptyOpts={}] Opsi empty state ramah.
 */
export function renderList(containerEl, templateEl, items = [], mapFn = (item) => item, emptyOpts = {}) {
    containerEl.replaceChildren();
    if (!Array.isArray(items) || items.length === 0) {
        const table = containerEl.closest('table');
        const colSpan = table ? table.querySelectorAll('thead th').length || 1 : 1;
        renderGridState(containerEl, {
            colSpan,
            title: emptyOpts.emptyTitle || 'Belum ada data',
            description: emptyOpts.emptyMessage || 'Tidak ada data yang cocok untuk ditampilkan saat ini.',
            actionLabel: emptyOpts.actionLabel,
            onAction: emptyOpts.onAction
        });
        return;
    }
    const batch = document.createDocumentFragment();
    for (const item of items) {
        batch.appendChild(renderTemplate(templateEl, mapFn(item)));
    }
    containerEl.appendChild(batch);
}

/**
 * Menampilkan state tabel (loading, kosong, atau gagal muat) dengan aksi pemulihan seperti
 * "Reset Filter" atau "Coba Lagi" di dalam sel tbody.
 *
 * @param {HTMLElement} containerEl Elemen tbody target.
 * @param {object} [options={}] Konfigurasi tampilan state.
 * @param {number} [options.colSpan] Jumlah kolom tabel (otomatis dihitung bila tidak dikirim).
 * @param {string} [options.title='Tidak ada data'] Judul ringkas state.
 * @param {string} [options.description=''] Penjelasan tambahan.
 * @param {string} [options.actionLabel] Label tombol pemulihan (opsional).
 * @param {() => void} [options.onAction] Callback tombol pemulihan (opsional).
 */
export function renderGridState(containerEl, {
    colSpan,
    title = 'Tidak ada data',
    description = '',
    actionLabel,
    onAction
} = {}) {
    const table = containerEl.closest('table');
    const resolvedSpan = colSpan || (table ? table.querySelectorAll('thead th').length || 1 : 1);

    const tr = document.createElement('tr');
    const td = document.createElement('td');
    td.colSpan = resolvedSpan;
    td.className = 'grid-empty-cell';

    const box = document.createElement('div');
    box.className = 'grid-state-box';

    const titleEl = document.createElement('span');
    titleEl.className = 'grid-state-title';
    titleEl.textContent = title;
    box.appendChild(titleEl);

    if (description) {
        const descEl = document.createElement('span');
        descEl.className = 'grid-state-desc';
        descEl.textContent = description;
        box.appendChild(descEl);
    }

    if (actionLabel && typeof onAction === 'function') {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'btn btn-outline btn-sm';
        btn.textContent = actionLabel;
        btn.addEventListener('click', onAction);
        box.appendChild(btn);
    }

    td.appendChild(box);
    tr.appendChild(td);
    containerEl.replaceChildren(tr);
}

/**
 * Menampilkan satu baris placeholder saat tabel tidak memiliki data (kompatibilitas pemanggil lama).
 *
 * @param {HTMLElement} containerEl Elemen tbody target.
 * @param {number} [colSpan=1] Jumlah kolom tabel.
 * @param {string} [message='Tidak ada data untuk ditampilkan.'] Pesan empty state.
 */
export function renderEmptyRow(containerEl, colSpan = 1, message = 'Tidak ada data untuk ditampilkan.') {
    renderGridState(containerEl, { colSpan, title: message });
}

/**
 * Mengisi nilai kontrol form berdasarkan nama properti objek data.
 *
 * @param {HTMLFormElement} formEl Elemen form target.
 * @param {Record<string, unknown>} [data={}] Data nilai awal field.
 */
export function fillForm(formEl, data = {}) {
    for (const [key, value] of Object.entries(data)) {
        const input = formEl.elements.namedItem(key);
        if (input && 'value' in input) {
            input.value = value ?? '';
        }
    }
}
