import { apiFetch, showToast } from '../core/ui.js';
import { formatDate } from '../core/format.js';
import { renderList } from '../core/template.js';

export async function mountExitClearance(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const resp = await apiFetch('/api/v1/exit-cases?page=0&size=20');
    if (!resp.ok) {
        showToast('Gagal memuat daftar kasus exit & clearance.', 'danger');
        return;
    }
    const items = await resp.json();
    renderList(containerEl.querySelector('[data-slot="rows"]'), rowTpl, items, (e) => ({
        ...e,
        lastWorkingDayFormatted: formatDate(e.lastWorkingDay),
        negativeLeaveLabel: e.hasNegativeLeaveBalance ? `${e.negativeLeaveDays} hari (ADVANCE_LEAVE)` : '-'
    }));
}
