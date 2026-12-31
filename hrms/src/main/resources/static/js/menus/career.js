/**
 * Modul Riwayat & Perubahan Karier menggunakan Dialog View terpusat (crudDialog.js).
 */

import { apiFetch, showToast } from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { formatDate } from '../core/format.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

/**
 * Memuat daftar riwayat perubahan karier karyawan.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu career.
 */
export async function mountCareer(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadCareer() {
        renderGridState(tbody, { title: 'Memuat riwayat karier...' });
        const resp = await apiFetch('/api/v1/career?page=0&size=20');
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat riwayat karier',
                actionLabel: 'Coba Lagi',
                onAction: loadCareer
            });
            showToast('Gagal memuat riwayat karier.', 'danger');
            return;
        }
        const items = await resp.json();
        const formatted = items.map((c) => ({
            ...c,
            skNumber: c.skNumber || '-',
            effectiveDateFormatted: formatDate(c.effectiveDate)
        }));
        renderList(tbody, rowTpl, formatted);

        if (formatted.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const item = formatted[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openCrudFlow({
                        initialMode: 'view',
                        buildView: async () => ({
                            title: `Riwayat Karier — ${item.employeeName}`,
                            subtitle: item.skNumber,
                            bodyEl: renderTemplate(viewBodyTpl, item).querySelector('.detail-grid'),
                            actions: []
                        })
                    });
                });
            });
        }
    }

    await loadCareer();
}
