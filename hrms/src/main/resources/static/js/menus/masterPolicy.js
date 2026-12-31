/**
 * Modul Kalender, Pay Group & Kebijakan Perusahaan.
 */

import { apiFetch, showToast } from '../core/ui.js';
import { formatDate } from '../core/format.js';
import { renderGridState, renderList } from '../core/template.js';

/**
 * Memuat daftar Pay Group dan Hari Libur Aktif.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu masterPolicy.
 */
export async function mountMasterPolicy(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const pgRowTpl = tplDoc.querySelector('template[data-tpl="paygroup-row"]');
    const holidayRowTpl = tplDoc.querySelector('template[data-tpl="holiday-row"]');

    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const pgTbody = containerEl.querySelector('[data-slot="paygroup-rows"]');
    const holidayTbody = containerEl.querySelector('[data-slot="holiday-rows"]');

    async function loadData() {
        renderGridState(pgTbody, { title: 'Memuat daftar pay group...' });
        renderGridState(holidayTbody, { title: 'Memuat kalender hari libur...' });

        const [pgResp, holResp] = await Promise.all([
            apiFetch('/api/v1/master/pay-groups?page=0&size=50'),
            apiFetch('/api/v1/master/holidays?page=0&size=50')
        ]);

        if (pgResp.ok) {
            const payGroups = await pgResp.json();
            renderList(pgTbody, pgRowTpl, payGroups, (pg) => ({
                ...pg,
                statusLabel: pg.active ? 'AKTIF' : 'NON_AKTIF'
            }));
        } else {
            renderGridState(pgTbody, {
                title: 'Gagal memuat pay group',
                actionLabel: 'Coba Lagi',
                onAction: loadData
            });
            showToast('Gagal memuat data kebijakan master.', 'danger');
        }

        if (holResp.ok) {
            const holidays = await holResp.json();
            renderList(holidayTbody, holidayRowTpl, holidays, (h) => ({
                ...h,
                holidayDate: formatDate(h.holidayDate)
            }));
        } else {
            renderGridState(holidayTbody, {
                title: 'Gagal memuat hari libur',
                actionLabel: 'Coba Lagi',
                onAction: loadData
            });
        }
    }

    await loadData();
}
