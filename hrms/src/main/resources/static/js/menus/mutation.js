/**
 * Modul Mutasi & Penempatan menggunakan Dialog View terpusat (crudDialog.js).
 */

import { apiFetch, showToast } from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { formatDate } from '../core/format.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

/**
 * Memuat daftar mutasi & penempatan karyawan.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu mutation.
 */
export async function mountMutation(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadMutations() {
        renderGridState(tbody, { title: 'Memuat daftar mutasi...' });
        const resp = await apiFetch('/api/v1/mutations?page=0&size=20');
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar mutasi',
                actionLabel: 'Coba Lagi',
                onAction: loadMutations
            });
            showToast('Gagal memuat daftar mutasi.', 'danger');
            return;
        }
        const items = await resp.json();
        const formatted = items.map((m) => ({
            ...m,
            effectiveDateFormatted: formatDate(m.effectiveDate)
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
                            title: `Mutasi — ${item.employeeName}`,
                            subtitle: item.employeeCode,
                            bodyEl: renderTemplate(viewBodyTpl, item).querySelector('.detail-grid'),
                            actions: []
                        })
                    });
                });
            });
        }
    }

    await loadMutations();
}
