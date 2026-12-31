/**
 * Modul Penggajian, Pajak PPh 21 & Slip Gaji.
 * Nominal uang di grid diformat rata kanan tanpa simbol mata uang (mata uang tercantum di header kolom).
 * Aksi berdampak besar (Lock, Reopen, Publish Slip) menampilkan ringkasan dampak sebelum eksekusi.
 */

import {
    apiFetch, clearButtonBusy, confirmAction, promptReasonDialog, setButtonBusy, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { formatInteger, formatNumber } from '../core/format.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

/**
 * Memuat modul Penggajian, Pajak PPh 21 & Slip Gaji.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu payroll.
 * @param {object} uiContext Konteks sesi aktif termasuk activeCompanyId & menuPermissions.
 */
export async function mountPayroll(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');

    const perms = uiContext?.menuPermissions?.payroll || { canUpdate: true };
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadRuns() {
        renderGridState(tbody, { title: 'Memuat daftar payroll run...' });
        const companyParam = uiContext?.activeCompanyId ? `&companyId=${uiContext.activeCompanyId}` : '';
        const resp = await apiFetch(`/api/v1/payroll/runs?page=0&size=20${companyParam}`);
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar payroll run',
                actionLabel: 'Coba Lagi',
                onAction: loadRuns
            });
            showToast('Gagal memuat daftar payroll run.', 'danger');
            return;
        }
        const items = await resp.json();
        renderList(tbody, rowTpl, items, (r) => ({
            ...r,
            employeeCountFormatted: formatInteger(r.employeeCount ?? 0),
            totalGrossFormatted: formatNumber(r.totalGross),
            totalDeductionFormatted: formatNumber(r.totalDeduction),
            totalNetFormatted: formatNumber(r.totalNet)
        }));

        if (items.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const item = items[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openRunView(item);
                });
            });
        }
    }

    async function openRunView(runItem) {
        await openCrudFlow({
            initialMode: 'view',
            size: 'wide',
            onRefreshGrid: loadRuns,
            buildView: async ({ closeToGrid }) => {
                const summaryImpact = `${formatInteger(runItem.employeeCount ?? 0)} karyawan · THP IDR ${formatNumber(runItem.totalNet)}`;
                const frag = renderTemplate(viewBodyTpl, {
                    ...runItem,
                    employeeCountFormatted: formatInteger(runItem.employeeCount ?? 0),
                    totalGrossFormatted: formatNumber(runItem.totalGross),
                    totalDeductionFormatted: formatNumber(runItem.totalDeduction),
                    totalNetFormatted: formatNumber(runItem.totalNet)
                });

                const actions = [];
                if (perms.canUpdate !== false) {
                    if (runItem.status === 'DRAFT' || runItem.status === 'CALCULATED') {
                        actions.push({
                            label: 'Hitung Payroll',
                            className: 'btn btn-primary',
                            onClick: async (btn, peers) => {
                                setButtonBusy(btn, 'Menghitung...', peers);
                                try {
                                    const r = await apiFetch(`/api/v1/payroll/runs/${runItem.id}/calculate`, {
                                        method: 'POST',
                                        idempotencyKey: crypto.randomUUID(),
                                        body: JSON.stringify({})
                                    });
                                    if (!r.ok) {
                                        const err = await r.json().catch(() => ({}));
                                        showToast(err.message || 'Gagal menghitung payroll.', 'danger');
                                        return;
                                    }
                                    showToast('Kalkulasi payroll selesai.', 'success');
                                    await loadRuns();
                                    closeToGrid();
                                } finally {
                                    clearButtonBusy(btn);
                                }
                            }
                        });
                    }
                    if (runItem.status === 'CALCULATED') {
                        actions.push({
                            label: 'Lock Payroll',
                            className: 'btn btn-success',
                            onClick: async (btn, peers) => {
                                const ok = await confirmAction({
                                    title: 'Kunci (Lock) Payroll Run?',
                                    message: `Dampak: mengunci ${summaryImpact}. Mutasi absensi/kompensasi berlaku mundur pada periode ini akan ditolak.`,
                                    confirmText: 'Lock Payroll',
                                    variant: 'success'
                                });
                                if (!ok) return;
                                setButtonBusy(btn, 'Mengunci...', peers);
                                try {
                                    const r = await apiFetch(`/api/v1/payroll/runs/${runItem.id}/lock`, {
                                        method: 'POST',
                                        idempotencyKey: crypto.randomUUID(),
                                        body: JSON.stringify({ exitOverride: false })
                                    });
                                    if (!r.ok) {
                                        const err = await r.json().catch(() => ({}));
                                        showToast(err.message || 'Gagal mengunci payroll.', 'danger');
                                        return;
                                    }
                                    showToast('Payroll run berhasil dikunci.', 'success');
                                    await loadRuns();
                                    closeToGrid();
                                } finally {
                                    clearButtonBusy(btn);
                                }
                            }
                        });
                    }
                    if (runItem.status === 'LOCKED') {
                        actions.push({
                            label: 'Publish Slip',
                            className: 'btn btn-primary',
                            onClick: async (btn, peers) => {
                                const ok = await confirmAction({
                                    title: 'Publikasikan Slip Gaji?',
                                    message: `Dampak: menerbitkan slip gaji untuk ${summaryImpact} agar dapat diakses karyawan.`,
                                    confirmText: 'Publish Slip',
                                    variant: 'primary'
                                });
                                if (!ok) return;
                                setButtonBusy(btn, 'Menerbitkan...', peers);
                                try {
                                    const r = await apiFetch(`/api/v1/payroll/runs/${runItem.id}/publish`, {
                                        method: 'POST',
                                        idempotencyKey: crypto.randomUUID()
                                    });
                                    if (!r.ok) {
                                        const err = await r.json().catch(() => ({}));
                                        showToast(err.message || 'Gagal menerbitkan slip gaji.', 'danger');
                                        return;
                                    }
                                    showToast('Slip gaji berhasil dipublikasikan.', 'success');
                                    await loadRuns();
                                    closeToGrid();
                                } finally {
                                    clearButtonBusy(btn);
                                }
                            }
                        });
                        actions.push({
                            label: 'Reopen Run',
                            className: 'btn btn-warning-outline',
                            onClick: async (btn, peers) => {
                                const reason = await promptReasonDialog({
                                    title: 'Buka Kembali (Reopen) Payroll?',
                                    message: `Dampak: membuka kunci ${summaryImpact} kembali ke status dapat dihitung ulang.`,
                                    confirmText: 'Reopen Payroll',
                                    variant: 'danger'
                                });
                                if (!reason) return;
                                setButtonBusy(btn, 'Membuka...', peers);
                                try {
                                    const r = await apiFetch(`/api/v1/payroll/runs/${runItem.id}/reopen`, {
                                        method: 'POST',
                                        idempotencyKey: crypto.randomUUID(),
                                        body: JSON.stringify({ reason })
                                    });
                                    if (!r.ok) {
                                        const err = await r.json().catch(() => ({}));
                                        showToast(err.message || 'Gagal membuka kembali payroll.', 'danger');
                                        return;
                                    }
                                    showToast('Payroll run dibuka kembali.', 'info');
                                    await loadRuns();
                                    closeToGrid();
                                } finally {
                                    clearButtonBusy(btn);
                                }
                            }
                        });
                    }
                }

                return {
                    title: `Detail Payroll Run — ${runItem.runCode}`,
                    subtitle: runItem.runType,
                    bodyEl: frag.querySelector('.detail-grid'),
                    actions
                };
            }
        });
    }

    await loadRuns();
}

/**
 * Menampilkan dialog konfirmasi khusus untuk aksi kritikal payroll (Lock, Reopen, Publish Slip)
 * beserta ringkasan dampaknya sebelum eksekusi.
 *
 * @param {HTMLElement} containerEl Kontainer menu payroll.
 * @param {string} title Judul dialog konfirmasi.
 * @param {string} summaryText Ringkasan dampak aksi (jumlah karyawan/nominal).
 * @param {() => Promise<void>} onConfirm Callback yang dijalankan setelah dikonfirmasi.
 */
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
