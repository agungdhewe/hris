/**
 * Modul Surat Peringatan (Disciplinary) menggunakan Dialog View terpusat (crudDialog.js).
 */

import { apiFetch, showToast } from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { formatDate } from '../core/format.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

/**
 * Memuat daftar Surat Peringatan karyawan.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu disciplinary.
 */
export async function mountDisciplinary(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadDisciplinary() {
        renderGridState(tbody, { title: 'Memuat daftar Surat Peringatan...' });
        const resp = await apiFetch('/api/v1/disciplinary?page=0&size=20');
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar Surat Peringatan',
                actionLabel: 'Coba Lagi',
                onAction: loadDisciplinary
            });
            showToast('Gagal memuat daftar Surat Peringatan.', 'danger');
            return;
        }
        const items = await resp.json();
        const formatted = items.map((d) => ({
            ...d,
            reason: d.reason || '-',
            periodRange: `${formatDate(d.startDate)} – ${formatDate(d.endDate)}`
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
                            title: `Surat Peringatan ${item.levelCode} — ${item.employeeName}`,
                            subtitle: item.employeeCode,
                            bodyEl: renderTemplate(viewBodyTpl, item).querySelector('.detail-grid'),
                            actions: []
                        })
                    });
                });
            });
        }
    }

    await loadDisciplinary();
}
