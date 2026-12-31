/**
 * Modul Kompensasi & Komponen Gaji menggunakan Dialog View terpusat (crudDialog.js).
 * Nominal ditampilkan rata kanan tanpa simbol mata uang di dalam sel tabel.
 */

import { apiFetch, showToast } from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { formatDate, formatNumber } from '../core/format.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

/**
 * Memuat daftar penugasan kompensasi karyawan.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu compensation.
 */
export async function mountCompensation(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadCompensations() {
        renderGridState(tbody, { title: 'Memuat data kompensasi...' });
        const resp = await apiFetch('/api/v1/compensation/assignments?page=0&size=20');
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar kompensasi',
                actionLabel: 'Coba Lagi',
                onAction: loadCompensations
            });
            showToast('Gagal memuat daftar kompensasi.', 'danger');
            return;
        }
        const items = await resp.json();
        const formatted = items.map((c) => ({
            ...c,
            amountFormatted: formatNumber(c.amount),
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
                            title: item.componentName,
                            subtitle: `${item.employeeCode} — ${item.employeeName}`,
                            bodyEl: renderTemplate(viewBodyTpl, item).querySelector('.detail-grid'),
                            actions: []
                        })
                    });
                });
            });
        }
    }

    await loadCompensations();
}
