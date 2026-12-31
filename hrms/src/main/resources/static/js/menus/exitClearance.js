/**
 * Modul Exit & Clearance Karyawan menggunakan Dialog View terpusat (crudDialog.js).
 */

import { apiFetch, showToast } from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { formatDate } from '../core/format.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

/**
 * Memuat daftar kasus exit & clearance karyawan.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu exitClearance.
 */
export async function mountExitClearance(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadExitCases() {
        renderGridState(tbody, { title: 'Memuat daftar kasus exit & clearance...' });
        const resp = await apiFetch('/api/v1/exit-cases?page=0&size=20');
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat kasus exit & clearance',
                actionLabel: 'Coba Lagi',
                onAction: loadExitCases
            });
            showToast('Gagal memuat daftar kasus exit & clearance.', 'danger');
            return;
        }
        const items = await resp.json();
        const formatted = items.map((item) => ({
            ...item,
            lastWorkingDayFormatted: formatDate(item.lastWorkingDay),
            negativeLeaveLabel: item.hasNegativeLeaveBalance
                ? `${item.negativeLeaveDays} hari (ADVANCE_LEAVE)`
                : '-'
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
                            title: `Exit Clearance — ${item.employeeName}`,
                            subtitle: item.employeeCode,
                            bodyEl: renderTemplate(viewBodyTpl, item).querySelector('.detail-grid'),
                            actions: []
                        })
                    });
                });
            });
        }
    }

    await loadExitCases();
}
