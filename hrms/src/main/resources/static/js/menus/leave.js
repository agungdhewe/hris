/**
 * Modul Cuti, Izin & Workflow Approval menggunakan Dialog View terpusat (crudDialog.js).
 * Mendukung aksi workflow Approve (success), Minta Revisi / REQUEST_REVISION (warning-outline + alasan),
 * dan Reject (danger-outline + alasan) di bawah tengah footer Dialog View sesuai GEMINI.md §2.2.
 */

import {
    apiFetch, clearButtonBusy, confirmAction, promptReasonDialog, setButtonBusy, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { formatDate } from '../core/format.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

/**
 * Memuat modul Cuti, Izin & Workflow Approval.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu leave.
 * @param {object} uiContext Konteks sesi aktif termasuk menuPermissions.
 */
export async function mountLeave(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');

    const perms = uiContext?.menuPermissions?.leave || { canApprove: false };
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadLeaves() {
        renderGridState(tbody, { title: 'Memuat pengajuan cuti & izin...' });
        const resp = await apiFetch('/api/v1/leaves?page=0&size=20');
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar pengajuan cuti',
                actionLabel: 'Coba Lagi',
                onAction: loadLeaves
            });
            showToast('Gagal memuat daftar pengajuan cuti.', 'danger');
            return;
        }
        const items = await resp.json();
        renderList(tbody, rowTpl, items, (r) => ({
            ...r,
            codeLabel: `#${r.id}`,
            dateRange: `${formatDate(r.startDate)} – ${formatDate(r.endDate)}`
        }));

        if (items.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const item = items[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openLeaveDetail(item);
                });
            });
        }
    }

    async function openLeaveDetail(item) {
        await openCrudFlow({
            initialMode: 'view',
            onRefreshGrid: loadLeaves,
            buildView: async ({ closeToGrid }) => {
                const dateRange = `${formatDate(item.startDate)} – ${formatDate(item.endDate)}`;
                const frag = renderTemplate(viewBodyTpl, {
                    ...item,
                    codeLabel: `#${item.id}`,
                    dateRange,
                    totalDaysLabel: `${item.totalDays} hari`,
                    reasonLabel: item.reason || '-'
                });

                const submitDecision = async (action, reason, btn, peers) => {
                    setButtonBusy(btn, 'Memproses...', peers);
                    try {
                        const resp = await apiFetch(`/api/v1/leaves/${item.id}/approval`, {
                            method: 'POST',
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify({ action, reason })
                        });
                        if (!resp.ok) {
                            const err = await resp.json().catch(() => ({}));
                            showToast(err.message || 'Gagal memproses keputusan approval.', 'danger');
                            return;
                        }
                        showToast('Keputusan approval berhasil disimpan.', 'success');
                        await loadLeaves();
                        closeToGrid();
                    } finally {
                        clearButtonBusy(btn);
                    }
                };

                const actions = [];
                if (item.status === 'PENDING' && perms.canApprove) {
                    actions.push({
                        label: 'Approve',
                        className: 'btn btn-success',
                        onClick: async (btn, peers) => {
                            const ok = await confirmAction({
                                title: 'Setujui Pengajuan Cuti?',
                                message: `Setujui pengajuan ${item.requestKind} (${dateRange})?`,
                                confirmText: 'Approve',
                                variant: 'success'
                            });
                            if (ok) {
                                await submitDecision('APPROVE', null, btn, peers);
                            }
                        }
                    });
                    actions.push({
                        label: 'Minta Revisi',
                        className: 'btn btn-warning-outline',
                        onClick: async (btn, peers) => {
                            const reason = await promptReasonDialog({
                                title: 'Minta Revisi Pengajuan',
                                message: 'Pengajuan akan dikembalikan ke status NEED_REVISION untuk diperbaiki pemohon.',
                                confirmText: 'Minta Revisi',
                                variant: 'primary'
                            });
                            if (reason) {
                                await submitDecision('REQUEST_REVISION', reason, btn, peers);
                            }
                        }
                    });
                    actions.push({
                        label: 'Reject',
                        className: 'btn btn-danger-outline',
                        onClick: async (btn, peers) => {
                            const reason = await promptReasonDialog({
                                title: 'Tolak Pengajuan Cuti',
                                message: 'Masukkan alasan penolakan untuk dicatat di audit trail.',
                                confirmText: 'Reject',
                                variant: 'danger'
                            });
                            if (reason) {
                                await submitDecision('REJECT', reason, btn, peers);
                            }
                        }
                    });
                }

                return {
                    title: `Detail Pengajuan — ${item.requestKind}`,
                    subtitle: `Pengajuan #${item.id}`,
                    bodyEl: frag.querySelector('.detail-grid'),
                    actions
                };
            }
        });
    }

    await loadLeaves();
}
