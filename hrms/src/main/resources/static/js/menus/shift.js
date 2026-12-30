import { apiFetch, showToast } from '../core/ui.js';
import { renderList } from '../core/template.js';

export async function mountShift(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');

    const resp = await apiFetch('/api/v1/shifts?page=0&size=50');
    if (!resp.ok) {
        showToast('Gagal memuat daftar shift.', 'danger');
        return;
    }
    const items = await resp.json();
    renderList(tbody, rowTpl, items, (s) => ({
        ...s,
        timeRange: `${s.startTime} - ${s.endTime}`,
        crossDayLabel: s.crossDay ? 'YA' : '-',
        statusLabel: s.active ? 'AKTIF' : 'NON_AKTIF'
    }));
}
