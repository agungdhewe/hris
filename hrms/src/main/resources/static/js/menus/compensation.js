import { apiFetch, showToast } from '../core/ui.js';
import { formatDate, formatNumber } from '../core/format.js';
import { renderList } from '../core/template.js';

export async function mountCompensation(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const resp = await apiFetch('/api/v1/compensation/assignments?page=0&size=20');
    if (!resp.ok) {
        showToast('Gagal memuat daftar kompensasi.', 'danger');
        return;
    }
    const items = await resp.json();
    renderList(containerEl.querySelector('[data-slot="rows"]'), rowTpl, items, (c) => ({
        ...c,
        amountFormatted: formatNumber(c.amount),
        effectiveDateFormatted: formatDate(c.effectiveDate)
    }));
}
