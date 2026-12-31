/**
 * Modul menu Jabatan mengikuti standar Grid → Dialog View (read-only) → Dialog Edit.
 * Menggunakan crudDialog.js untuk siklus lihat, tambah, ubah, dan nonaktifkan jabatan.
 */

import {
    apiFetch, createSearchableCombobox, promptReasonDialog, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { applyBadge } from '../core/format.js';
import { renderGridState, renderList } from '../core/template.js';

/**
 * Memuat modul Master Jabatan (Job Position).
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu jobPosition.
 * @param {object} uiContext Konteks sesi aktif termasuk activeCompanyId & menuPermissions.
 */
export async function mountJobPosition(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    const editFormTpl = tplDoc.querySelector('template[data-tpl="edit-form"]');

    const perms = uiContext?.menuPermissions?.jobPosition || { canRead: true, canCreate: true, canUpdate: true, canDelete: true };
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const newPosBtn = containerEl.querySelector('[data-action="new-position"]');
    if (newPosBtn) {
        newPosBtn.hidden = perms.canCreate === false;
    }

    const tbody = containerEl.querySelector('[data-slot="rows"]');
    const filterToggleBtn = containerEl.querySelector('[data-action="toggle-filter"]');
    const filterCountBadge = containerEl.querySelector('[data-slot="filter-count"]');
    const filterPanel = containerEl.querySelector('[data-slot="filter-panel"]');
    const resetFilterBtn = containerEl.querySelector('[data-action="reset-filter"]');

    const companies = Array.isArray(uiContext?.allowedCompanies) ? uiContext.allowedCompanies : [];
    const companyMap = new Map(companies.map((c) => [c.id, c]));
    let allPositions = [];
    const filters = { query: '', grade: '', status: '' };

    function updateFilterBadge() {
        const count = [filters.query, filters.grade, filters.status].filter(Boolean).length;
        if (filterCountBadge) {
            filterCountBadge.textContent = String(count);
            filterCountBadge.hidden = count === 0;
        }
        filterToggleBtn?.classList.toggle('has-active', count > 0);
    }

    function resetFilters() {
        filters.query = '';
        filters.grade = '';
        filters.status = '';
        filterPanel?.reset();
        updateFilterBadge();
        renderPositions();
    }

    function renderPositions() {
        const q = filters.query.toLowerCase();
        const g = filters.grade.toLowerCase();
        const filtered = allPositions.filter((p) => {
            if (q && !`${p.positionCode || ''} ${p.name || ''}`.toLowerCase().includes(q)) {
                return false;
            }
            if (g && !(p.gradeCode || '').toLowerCase().includes(g)) {
                return false;
            }
            if (filters.status === 'ACTIVE' && !p.active) {
                return false;
            }
            if (filters.status === 'INACTIVE' && p.active) {
                return false;
            }
            return true;
        });

        const hasActiveFilter = Boolean(filters.query || filters.grade || filters.status);
        if (filtered.length === 0 && hasActiveFilter) {
            renderGridState(tbody, {
                title: 'Tidak ada jabatan yang cocok dengan filter',
                description: 'Ubah kriteria pencarian atau reset filter untuk melihat semua jabatan.',
                actionLabel: 'Reset Filter',
                onAction: resetFilters
            });
            return;
        }

        renderList(tbody, rowTpl, filtered, (p) => ({
            ...p,
            companyName: companyMap.get(p.companyId)?.name || `#${p.companyId}`,
            gradeCode: p.gradeCode || '-',
            statusLabel: p.active ? 'AKTIF' : 'NON_AKTIF'
        }), {
            emptyTitle: 'Belum ada data jabatan',
            emptyMessage: 'Tambahkan jabatan baru untuk mulai mengelola daftar jabatan perusahaan.'
        });

        if (filtered.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const pos = filtered[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openPositionCrud(pos, 'view');
                });
            });
        }
    }

    async function loadPositions() {
        renderGridState(tbody, { title: 'Memuat daftar jabatan...' });
        const companyParam = uiContext?.activeCompanyId ? `&companyId=${uiContext.activeCompanyId}` : '';
        const resp = await apiFetch(`/api/v1/master/job-positions?page=0&size=100${companyParam}`);
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar jabatan',
                description: 'Periksa koneksi atau coba lagi.',
                actionLabel: 'Coba Lagi',
                onAction: loadPositions
            });
            showToast('Gagal memuat daftar jabatan.', 'danger');
            return;
        }
        allPositions = await resp.json();
        renderPositions();
    }

    async function openPositionCrud(position, initialMode = 'view') {
        await openCrudFlow({
            initialMode,
            onRefreshGrid: loadPositions,
            buildView: position ? async ({ switchToEdit }) => {
                const frag = viewBodyTpl.content.cloneNode(true);
                const bodyEl = frag.querySelector('.stack-panel');

                frag.querySelector('[data-field="positionCode"]').textContent = position.positionCode;
                frag.querySelector('[data-field="companyName"]').textContent = companyMap.get(position.companyId)?.name || `#${position.companyId}`;
                frag.querySelector('[data-field="gradeCode"]').textContent = position.gradeCode || '-';

                const statusBadge = frag.querySelector('[data-field="statusLabel"]');
                const statusText = position.active ? 'AKTIF' : 'NON_AKTIF';
                statusBadge.textContent = statusText;
                applyBadge(statusBadge, statusText);

                const actions = [];
                if (perms.canUpdate !== false) {
                    actions.push({ label: 'Edit', className: 'btn btn-primary', onClick: switchToEdit });
                }

                return {
                    title: position.name,
                    subtitle: position.positionCode,
                    bodyEl,
                    actions
                };
            } : undefined,
            buildEdit: ({ fromView }) => {
                const frag = editFormTpl.content.cloneNode(true);
                const formEl = frag.querySelector('[data-form="position"]');
                const companyWrap = frag.querySelector('[data-slot="company-combo-wrap"]');
                const companySlot = frag.querySelector('[data-slot="company-combo"]');

                let selectedCompanyId = position?.companyId || uiContext?.activeCompanyId || (companies[0]?.id ?? null);

                if (fromView && position) {
                    companyWrap.hidden = true;
                    formEl.elements.positionCode.value = position.positionCode;
                    formEl.elements.positionCode.readOnly = true;
                    formEl.elements.name.value = position.name;
                    formEl.elements.gradeCode.value = position.gradeCode || '';
                } else if (companies.length <= 1) {
                    companyWrap.hidden = true;
                } else {
                    createSearchableCombobox(companySlot, {
                        options: companies.map((c) => ({
                            value: c.id,
                            name: c.name,
                            code: c.code || c.companyCode,
                            active: c.active !== false
                        })),
                        placeholder: '-- Pilih Perusahaan --',
                        unitLabel: 'perusahaan',
                        initialValue: selectedCompanyId,
                        onSelect: (opt) => { selectedCompanyId = opt ? Number(opt.value) : null; }
                    });
                }

                return {
                    title: fromView ? 'Edit Jabatan' : 'Tambah Jabatan',
                    subtitle: fromView && position ? position.positionCode : '',
                    formEl,
                    canDelete: fromView && perms.canDelete !== false && Boolean(position?.active),
                    deleteLabel: 'Nonaktifkan',
                    validate: ({ setError }) => {
                        if (!fromView && !selectedCompanyId) {
                            setError(companySlot, 'Pilih perusahaan terlebih dahulu.');
                        }
                    },
                    onSave: async (form) => {
                        const url = fromView ? `/api/v1/master/job-positions/${position.id}` : '/api/v1/master/job-positions';
                        const method = fromView ? 'PUT' : 'POST';
                        const payload = fromView
                            ? {
                                name: form.elements.name.value.trim(),
                                gradeCode: form.elements.gradeCode.value.trim() || null,
                                version: position.version
                            }
                            : {
                                companyId: selectedCompanyId,
                                positionCode: form.elements.positionCode.value.trim(),
                                name: form.elements.name.value.trim(),
                                gradeCode: form.elements.gradeCode.value.trim() || null
                            };
                        const resp = await apiFetch(url, {
                            method,
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify(payload)
                        });
                        const data = await resp.json().catch(() => ({}));
                        if (!resp.ok) {
                            const err = new Error(data.message || 'Gagal menyimpan jabatan.');
                            err.fieldErrors = data.field_errors;
                            throw err;
                        }
                        showToast(fromView ? 'Jabatan diperbarui.' : 'Jabatan berhasil ditambahkan.', 'success');
                    },
                    onDelete: async () => {
                        const reason = await promptReasonDialog({
                            title: 'Nonaktifkan Jabatan?',
                            message: `Jabatan ${position.name} akan dinonaktifkan.`,
                            confirmText: 'Nonaktifkan',
                            variant: 'danger'
                        });
                        if (!reason) {
                            return false;
                        }
                        const resp = await apiFetch(`/api/v1/master/job-positions/${position.id}/deactivate`, {
                            method: 'POST',
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify({ reason })
                        });
                        if (!resp.ok) {
                            const err = await resp.json().catch(() => ({}));
                            showToast(err.message || 'Gagal menonaktifkan jabatan.', 'danger');
                            return false;
                        }
                        showToast('Jabatan dinonaktifkan.', 'info');
                        return true;
                    }
                };
            }
        });
    }

    if (filterToggleBtn && filterPanel) {
        filterToggleBtn.addEventListener('click', () => {
            const isOpen = filterPanel.hidden;
            filterPanel.hidden = !isOpen;
            filterToggleBtn.setAttribute('aria-expanded', String(isOpen));
            filterToggleBtn.classList.toggle('is-open', isOpen);
        });
    }

    if (filterPanel) {
        filterPanel.addEventListener('submit', (e) => {
            e.preventDefault();
            filters.query = filterPanel.elements.query.value.trim();
            filters.grade = filterPanel.elements.grade.value.trim();
            filters.status = filterPanel.elements.status.value;
            updateFilterBadge();
            renderPositions();
        });
    }

    if (resetFilterBtn) {
        resetFilterBtn.addEventListener('click', resetFilters);
    }

    if (newPosBtn) {
        newPosBtn.addEventListener('click', () => openPositionCrud(null, 'create'));
    }

    await loadPositions();
}
