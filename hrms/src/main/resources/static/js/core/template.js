/**
 * Helper rendering template HTML modular (<template data-tpl="...">) secara aman.
 * Menggunakan textContent untuk mencegah XSS; dilarang memakai innerHTML untuk data API.
 */

import { applyBadge } from './format.js';

export function renderTemplate(templateEl, data = {}) {
    const fragment = templateEl.content.cloneNode(true);
    for (const [key, value] of Object.entries(data)) {
        const target = fragment.querySelector(`[data-field="${key}"]`);
        if (target) {
            const text = value ?? '';
            target.textContent = text;
            if (target.classList.contains('badge')) {
                applyBadge(target, text);
            }
        }
    }
    return fragment;
}

export function renderList(containerEl, templateEl, items = [], mapFn = (item) => item) {
    containerEl.replaceChildren();
    if (!Array.isArray(items) || items.length === 0) {
        const table = containerEl.closest('table');
        const colSpan = table ? table.querySelectorAll('thead th').length || 1 : 1;
        renderEmptyRow(containerEl, colSpan);
        return;
    }
    const batch = document.createDocumentFragment();
    for (const item of items) {
        batch.appendChild(renderTemplate(templateEl, mapFn(item)));
    }
    containerEl.appendChild(batch);
}

export function renderEmptyRow(containerEl, colSpan = 1, message = 'Tidak ada data untuk ditampilkan.') {
    const tr = document.createElement('tr');
    const td = document.createElement('td');
    td.colSpan = colSpan;
    td.className = 'grid-empty-cell';
    td.textContent = message;
    tr.appendChild(td);
    containerEl.replaceChildren(tr);
}

export function fillForm(formEl, data = {}) {
    for (const [key, value] of Object.entries(data)) {
        const input = formEl.elements.namedItem(key);
        if (input && 'value' in input) {
            input.value = value ?? '';
        }
    }
}
