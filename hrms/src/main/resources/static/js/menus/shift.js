/**
 * Modul Manajemen Shift & Jadwal Kerja menggunakan lifecycle dialog terpusat (crudDialog.js).
 * Mendukung pembuatan shift baru, Dialog View detail aturan istirahat/grace, serta penonaktifan shift.
 */

import {
    apiFetch, clearButtonBusy, promptReasonDialog, setButtonBusy, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

/**
 * Memuat modul Manajemen Shift & Jadwal Kerja.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu shift.
 * @param {object} uiContext Konteks sesi aktif termasuk activeCompanyId & menuPermissions.
 */
export async function mountShift(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    const createFormTpl = tplDoc.querySelector('template[data-tpl="create-form"]');

    const perms = uiContext?.menuPermissions?.shift || { canCreate: true, canDelete: true };
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const newShiftBtn = containerEl.querySelector('[data-action="new-shift"]');
    if (newShiftBtn) {
        newShiftBtn.hidden = perms.canCreate === false;
    }
    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadShifts() {
        renderGridState(tbody, { title: 'Memuat daftar shift...' });
        const resp = await apiFetch('/api/v1/shifts?page=0&size=50');
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar shift',
                actionLabel: 'Coba Lagi',
                onAction: loadShifts
            });
            showToast('Gagal memuat daftar shift.', 'danger');
            return;
        }
        const items = await resp.json();
        renderList(tbody, rowTpl, items, (s) => ({
            ...s,
            timeRange: `${s.startTime} – ${s.endTime}`,
            crossDayLabel: s.crossDay ? 'YA' : '-',
            statusLabel: s.active ? 'AKTIF' : 'NON_AKTIF'
        }));

        if (items.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const shift = items[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openShiftView(shift);
                });
            });
        }
    }

    async function openShiftView(shift) {
        await openCrudFlow({
            initialMode: 'view',
            onRefreshGrid: loadShifts,
            buildView: async ({ closeToGrid }) => {
                const frag = renderTemplate(viewBodyTpl, {
                    ...shift,
                    timeRange: `${shift.startTime} – ${shift.endTime}`,
                    crossDayLabel: shift.crossDay ? 'YA' : '-',
                    breakInfo: `${shift.breakMinutes ?? 0} mnt (${shift.breakMode || '-'})`,
                    graceInfo: `${shift.graceMode || '-'} (${shift.lateGraceMinutes ?? 0} mnt)`,
                    statusLabel: shift.active ? 'AKTIF' : 'NON_AKTIF'
                });

                const actions = [];
                if (shift.active && perms.canDelete !== false) {
                    actions.push({
                        label: 'Nonaktifkan Shift',
                        className: 'btn btn-danger-outline',
                        onClick: async (btn, peers) => {
                            const reason = await promptReasonDialog({
                                title: 'Nonaktifkan Shift?',
                                message: `Shift ${shift.name} (${shift.shiftCode}) tidak akan bisa dijadwalkan untuk penugasan baru.`,
                                confirmText: 'Nonaktifkan',
                                variant: 'danger'
                            });
                            if (!reason) return;
                            setButtonBusy(btn, 'Memproses...', peers);
                            try {
                                const resp = await apiFetch(`/api/v1/shifts/${shift.id}/deactivate`, {
                                    method: 'POST',
                                    idempotencyKey: crypto.randomUUID(),
                                    body: JSON.stringify({ reason })
                                });
                                if (!resp.ok) {
                                    const err = await resp.json().catch(() => ({}));
                                    showToast(err.message || 'Gagal menonaktifkan shift.', 'danger');
                                    return;
                                }
                                showToast('Shift berhasil dinonaktifkan.', 'info');
                                await loadShifts();
                                closeToGrid();
                            } finally {
                                clearButtonBusy(btn);
                            }
                        }
                    });
                }

                return {
                    title: shift.name,
                    subtitle: shift.shiftCode,
                    bodyEl: frag.querySelector('.detail-grid'),
                    actions
                };
            }
        });
    }

    if (newShiftBtn) {
        newShiftBtn.addEventListener('click', async () => {
            await openCrudFlow({
                initialMode: 'create',
                onRefreshGrid: loadShifts,
                buildEdit: () => {
                    const frag = createFormTpl.content.cloneNode(true);
                    const formEl = frag.querySelector('[data-form="shift"]');

                    return {
                        title: 'Tambah Shift Kerja',
                        formEl,
                        onSave: async (form) => {
                            const resp = await apiFetch('/api/v1/shifts', {
                                method: 'POST',
                                idempotencyKey: crypto.randomUUID(),
                                body: JSON.stringify({
                                    companyId: uiContext?.activeCompanyId || null,
                                    shiftCode: form.elements.shiftCode.value.trim(),
                                    name: form.elements.name.value.trim(),
                                    startTime: form.elements.startTime.value,
                                    endTime: form.elements.endTime.value,
                                    irregular: false,
                                    breakMinutes: Number(form.elements.breakMinutes.value || 0),
                                    breakMode: form.elements.breakMode.value,
                                    graceMode: form.elements.graceMode.value,
                                    lateGraceMinutes: Number(form.elements.lateGraceMinutes.value || 0)
                                })
                            });
                            const data = await resp.json().catch(() => ({}));
                            if (!resp.ok) {
                                const err = new Error(data.message || 'Gagal menyimpan shift.');
                                err.fieldErrors = data.field_errors;
                                throw err;
                            }
                            showToast('Shift baru berhasil ditambahkan.', 'success');
                        }
                    };
                }
            });
        });
    }

    await loadShifts();
}
