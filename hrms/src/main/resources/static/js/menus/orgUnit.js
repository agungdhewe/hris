/**
 * Modul menu Struktur Organisasi mengikuti standar Grid → Dialog View (read-only) → Dialog Edit.
 * Menggunakan crudDialog.js untuk siklus lihat, tambah, ubah, dan nonaktifkan unit organisasi.
 */

import {
    apiFetch, createSearchableCombobox, promptReasonDialog, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { applyBadge } from '../core/format.js';
import { renderGridState, renderList } from '../core/template.js';

/**
 * Memuat modul Struktur Organisasi.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu orgUnit.
 * @param {object} uiContext Konteks sesi aktif termasuk activeCompanyId & menuPermissions.
 */
export async function mountOrgUnit(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    const childRowTpl = tplDoc.querySelector('template[data-tpl="child-row"]');
    const editFormTpl = tplDoc.querySelector('template[data-tpl="edit-form"]');

    const perms = uiContext?.menuPermissions?.orgUnit || { canRead: true, canCreate: true, canUpdate: true, canDelete: true };
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const newUnitBtn = containerEl.querySelector('[data-action="new-unit"]');
    if (newUnitBtn) {
        newUnitBtn.hidden = perms.canCreate === false;
    }

    const tbody = containerEl.querySelector('[data-slot="rows"]');
    const filterToggleBtn = containerEl.querySelector('[data-action="toggle-filter"]');
    const filterCountBadge = containerEl.querySelector('[data-slot="filter-count"]');
    const filterPanel = containerEl.querySelector('[data-slot="filter-panel"]');
    const resetFilterBtn = containerEl.querySelector('[data-action="reset-filter"]');

    const companies = Array.isArray(uiContext?.allowedCompanies) ? uiContext.allowedCompanies : [];
    const companyMap = new Map(companies.map((c) => [c.id, c]));
    let currentUnits = [];
    let unitMap = new Map();
    const filters = { query: '', level: '', status: '' };

    function updateFilterBadge() {
        const count = [filters.query, filters.level, filters.status].filter(Boolean).length;
        if (filterCountBadge) {
            filterCountBadge.textContent = String(count);
            filterCountBadge.hidden = count === 0;
        }
        filterToggleBtn?.classList.toggle('has-active', count > 0);
    }

    function resetFilters() {
        filters.query = '';
        filters.level = '';
        filters.status = '';
        filterPanel?.reset();
        updateFilterBadge();
        renderUnits();
    }

    function renderUnits() {
        const q = filters.query.toLowerCase();
        const filtered = currentUnits.filter((u) => {
            if (q && !`${u.unitCode || ''} ${u.name || ''}`.toLowerCase().includes(q)) {
                return false;
            }
            if (filters.level === 'ROOT' && u.parentUnitId) {
                return false;
            }
            if (filters.level === 'CHILD' && !u.parentUnitId) {
                return false;
            }
            if (filters.status === 'ACTIVE' && !u.active) {
                return false;
            }
            if (filters.status === 'INACTIVE' && u.active) {
                return false;
            }
            return true;
        });

        const hasActiveFilter = Boolean(filters.query || filters.level || filters.status);
        if (filtered.length === 0 && hasActiveFilter) {
            renderGridState(tbody, {
                title: 'Tidak ada unit organisasi yang cocok dengan filter',
                description: 'Ubah kriteria pencarian atau reset filter untuk melihat semua unit.',
                actionLabel: 'Reset Filter',
                onAction: resetFilters
            });
            return;
        }

        renderList(tbody, rowTpl, filtered, (u) => {
            const parent = u.parentUnitId ? unitMap.get(u.parentUnitId) : null;
            return {
                ...u,
                parentName: parent ? `${parent.unitCode} — ${parent.name}` : '-',
                companyName: companyMap.get(u.companyId)?.name || `#${u.companyId}`,
                statusLabel: u.active ? 'AKTIF' : 'NON_AKTIF'
            };
        }, {
            emptyTitle: 'Belum ada unit organisasi',
            emptyMessage: 'Tambahkan unit organisasi untuk mulai membentuk struktur perusahaan.'
        });

        if (filtered.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const unit = filtered[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openOrgUnitCrud(unit, 'view');
                });
            });
        }
    }

    async function loadUnits() {
        renderGridState(tbody, { title: 'Memuat daftar unit organisasi...' });
        const companyParam = uiContext?.activeCompanyId ? `&companyId=${uiContext.activeCompanyId}` : '';
        const resp = await apiFetch(`/api/v1/master/org-units?page=0&size=200${companyParam}`);
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat struktur organisasi',
                description: 'Periksa koneksi atau coba lagi.',
                actionLabel: 'Coba Lagi',
                onAction: loadUnits
            });
            showToast('Gagal memuat struktur organisasi.', 'danger');
            return;
        }
        currentUnits = await resp.json();
        unitMap = new Map(currentUnits.map((u) => [u.id, u]));
        renderUnits();
    }

    async function openOrgUnitCrud(unit, initialMode = 'view') {
        await openCrudFlow({
            initialMode,
            onRefreshGrid: loadUnits,
            buildView: unit ? async ({ switchToEdit }) => {
                const frag = viewBodyTpl.content.cloneNode(true);
                const bodyEl = frag.querySelector('.stack-panel');
                const parent = unit.parentUnitId ? unitMap.get(unit.parentUnitId) : null;

                frag.querySelector('[data-field="unitCode"]').textContent = unit.unitCode;
                frag.querySelector('[data-field="companyName"]').textContent = companyMap.get(unit.companyId)?.name || `#${unit.companyId}`;
                frag.querySelector('[data-field="parentName"]').textContent = parent ? `${parent.unitCode} — ${parent.name}` : '-';

                const statusBadge = frag.querySelector('[data-field="statusLabel"]');
                const statusText = unit.active ? 'AKTIF' : 'NON_AKTIF';
                statusBadge.textContent = statusText;
                applyBadge(statusBadge, statusText);

                const children = currentUnits.filter((u) => u.parentUnitId === unit.id);
                renderList(frag.querySelector('[data-slot="child-rows"]'), childRowTpl, children, (c) => ({
                    ...c,
                    statusLabel: c.active ? 'AKTIF' : 'NON_AKTIF'
                }), {
                    emptyTitle: 'Tidak ada sub-unit langsung',
                    emptyMessage: 'Unit ini belum memiliki unit bawahan.'
                });

                const actions = [];
                if (perms.canUpdate !== false) {
                    actions.push({ label: 'Edit', className: 'btn btn-primary', onClick: switchToEdit });
                }

                return {
                    title: unit.name,
                    subtitle: unit.unitCode,
                    bodyEl,
                    actions
                };
            } : undefined,
            buildEdit: ({ fromView }) => {
                const frag = editFormTpl.content.cloneNode(true);
                const formEl = frag.querySelector('[data-form="unit"]');
                const companyWrap = frag.querySelector('[data-slot="company-combo-wrap"]');
                const companySlot = frag.querySelector('[data-slot="company-combo"]');
                const parentSlot = frag.querySelector('[data-slot="parent-combo"]');

                let selectedCompanyId = unit?.companyId || uiContext?.activeCompanyId || (companies[0]?.id ?? null);
                let parentUnitId = fromView && unit ? (unit.parentUnitId || null) : null;

                if (fromView && unit) {
                    companyWrap.hidden = true;
                    formEl.elements.unitCode.value = unit.unitCode;
                    formEl.elements.unitCode.readOnly = true;
                    formEl.elements.name.value = unit.name;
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

                const parentOptions = currentUnits
                    .filter((u) => !fromView || u.id !== unit.id)
                    .filter((u) => !selectedCompanyId || u.companyId === selectedCompanyId)
                    .map((u) => ({
                        value: u.id,
                        name: u.name,
                        code: u.unitCode,
                        active: u.active !== false
                    }));

                createSearchableCombobox(parentSlot, {
                    options: parentOptions,
                    placeholder: '-- Pilih Induk Unit (Opsional) --',
                    unitLabel: 'unit',
                    allowClear: true,
                    initialValue: parentUnitId,
                    onSelect: (opt) => { parentUnitId = opt ? Number(opt.value) : null; }
                });

                return {
                    title: fromView ? 'Edit Unit Organisasi' : 'Tambah Unit Organisasi',
                    subtitle: fromView && unit ? unit.unitCode : '',
                    formEl,
                    canDelete: fromView && perms.canDelete !== false && Boolean(unit?.active),
                    deleteLabel: 'Nonaktifkan',
                    validate: ({ setError }) => {
                        if (!fromView && !selectedCompanyId) {
                            setError(companySlot, 'Pilih perusahaan terlebih dahulu.');
                        }
                    },
                    onSave: async (form) => {
                        const url = fromView ? `/api/v1/master/org-units/${unit.id}` : '/api/v1/master/org-units';
                        const method = fromView ? 'PUT' : 'POST';
                        const payload = fromView
                            ? {
                                parentUnitId,
                                name: form.elements.name.value.trim(),
                                version: unit.version
                            }
                            : {
                                companyId: selectedCompanyId,
                                parentUnitId,
                                unitCode: form.elements.unitCode.value.trim(),
                                name: form.elements.name.value.trim()
                            };
                        const resp = await apiFetch(url, {
                            method,
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify(payload)
                        });
                        const data = await resp.json().catch(() => ({}));
                        if (!resp.ok) {
                            const err = new Error(data.message || 'Gagal menyimpan unit organisasi.');
                            err.fieldErrors = data.field_errors;
                            throw err;
                        }
                        showToast(fromView ? 'Unit organisasi diperbarui.' : 'Unit organisasi ditambahkan.', 'success');
                    },
                    onDelete: async () => {
                        const reason = await promptReasonDialog({
                            title: 'Nonaktifkan Unit?',
                            message: `Unit ${unit.name} akan dinonaktifkan.`,
                            confirmText: 'Nonaktifkan',
                            variant: 'danger'
                        });
                        if (!reason) {
                            return false;
                        }
                        const resp = await apiFetch(`/api/v1/master/org-units/${unit.id}/deactivate`, {
                            method: 'POST',
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify({ reason })
                        });
                        if (!resp.ok) {
                            const err = await resp.json().catch(() => ({}));
                            showToast(err.message || 'Gagal menonaktifkan unit.', 'danger');
                            return false;
                        }
                        showToast('Unit organisasi dinonaktifkan.', 'info');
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
            filters.level = filterPanel.elements.level.value;
            filters.status = filterPanel.elements.status.value;
            updateFilterBadge();
            renderUnits();
        });
    }

    if (resetFilterBtn) {
        resetFilterBtn.addEventListener('click', resetFilters);
    }

    if (newUnitBtn) {
        newUnitBtn.addEventListener('click', () => openOrgUnitCrud(null, 'create'));
    }

    await loadUnits();
}
