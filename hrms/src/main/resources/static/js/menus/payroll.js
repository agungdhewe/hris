import { apiFetch, clearButtonBusy, setButtonBusy, showToast } from '../core/ui.js';
import { formatNumber } from '../core/format.js';
import { renderList } from '../core/template.js';

export async function mountPayroll(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const resp = await apiFetch('/api/v1/payroll/runs?page=0&size=20');
    if (!resp.ok) {
        showToast('Gagal memuat daftar payroll run.', 'danger');
        return;
    }
    const items = await resp.json();
    renderList(containerEl.querySelector('[data-slot="rows"]'), rowTpl, items, (r) => ({
        ...r,
        totalGrossFormatted: formatNumber(r.totalGross),
        totalDeductionFormatted: formatNumber(r.totalDeduction),
        totalNetFormatted: formatNumber(r.totalNet)
    }));
}

export async function confirmCriticalPayrollAction(containerEl, title, summaryText, onConfirm) {
    const modal = containerEl.querySelector('[data-slot="confirm-modal"]');
    if (!modal) {
        return;
    }
    modal.querySelector('[data-slot="confirm-title"]').textContent = title;
    modal.querySelector('[data-slot="confirm-summary"]').textContent = summaryText;
    const cancelBtn = modal.querySelector('[data-action="cancel-confirm"]');
    const proceedBtn = modal.querySelector('[data-action="proceed-confirm"]');
    modal.hidden = false;

    const cleanup = () => {
        modal.hidden = true;
        clearButtonBusy(proceedBtn);
    };

    cancelBtn.onclick = cleanup;
    proceedBtn.onclick = async () => {
        setButtonBusy(proceedBtn, 'Memproses...');
        try {
            await onConfirm();
        } finally {
            cleanup();
        }
    };
}
