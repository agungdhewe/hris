import { apiFetch } from '../core/ui.js';
import { formatDate } from '../core/format.js';
import { renderList } from '../core/template.js';

export async function mountAttendance(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const sumTpl = tplDoc.querySelector('template[data-tpl="summary-row"]');
    const otTpl = tplDoc.querySelector('template[data-tpl="overtime-row"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const [sumResp, otResp] = await Promise.all([
        apiFetch('/api/v1/attendance/summaries?page=0&size=20'),
        apiFetch('/api/v1/attendance/overtimes?page=0&size=20')
    ]);

    if (sumResp.ok) {
        const items = await sumResp.json();
        renderList(containerEl.querySelector('[data-slot="summary-rows"]'), sumTpl, items, (r) => ({
            ...r,
            shiftWorkDate: formatDate(r.shiftWorkDate)
        }));
    }
    if (otResp.ok) {
        const items = await otResp.json();
        renderList(containerEl.querySelector('[data-slot="overtime-rows"]'), otTpl, items, (r) => ({
            ...r,
            workDate: formatDate(r.workDate)
        }));
    }
}
