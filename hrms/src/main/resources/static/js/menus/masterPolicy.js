import { apiFetch } from '../core/ui.js';
import { formatDate } from '../core/format.js';
import { renderList } from '../core/template.js';

export async function mountMasterPolicy(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const pgRowTpl = tplDoc.querySelector('template[data-tpl="paygroup-row"]');
    const holidayRowTpl = tplDoc.querySelector('template[data-tpl="holiday-row"]');

    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const pgTbody = containerEl.querySelector('[data-slot="paygroup-rows"]');
    const holidayTbody = containerEl.querySelector('[data-slot="holiday-rows"]');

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
    }

    if (holResp.ok) {
        const holidays = await holResp.json();
        renderList(holidayTbody, holidayRowTpl, holidays, (h) => ({
            ...h,
            holidayDate: formatDate(h.holidayDate)
        }));
    }
}
