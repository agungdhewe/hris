/**
 * Modul menu Perusahaan & Klien menggunakan lifecycle dialog terpusat (crudDialog.js).
 * Dialog View menampilkan pasangan Perusahaan dengan pohon Struktur Organisasi hierarkis.
 */

import { apiFetch, promptReasonDialog, showToast } from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { applyBadge } from '../core/format.js';
import { renderGridState, renderList } from '../core/template.js';

/**
 * Merender pohon hierarkis org_unit secara rekursif menggunakan DOM API aman (textContent).
 *
 * @param {HTMLElement} containerEl Elemen wadah pohon organisasi.
 * @param {Array<object>} nodes Daftar node OrgUnitNode dari API.
 */
function renderOrgTree(containerEl, nodes) {
    containerEl.replaceChildren();
    if (!Array.isArray(nodes) || nodes.length === 0) {
        const empty = document.createElement('p');
        empty.className = 'text-muted';
        empty.textContent = 'Belum ada unit organisasi pada perusahaan ini.';
        containerEl.appendChild(empty);
        return;
    }

    const buildList = (list) => {
        const ul = document.createElement('ul');
        ul.className = 'org-tree-list';
        for (const node of list) {
            const li = document.createElement('li');
            li.className = 'org-tree-item';

            const row = document.createElement('div');
            row.className = 'org-tree-node';

            const code = document.createElement('span');
            code.className = 'text-mono text-muted';
            code.textContent = node.unitCode;

            const name = document.createElement('span');
            name.textContent = node.name;

            const badge = document.createElement('span');
            const statusText = node.active ? 'AKTIF' : 'NON_AKTIF';
            badge.textContent = statusText;
            applyBadge(badge, statusText);

            row.append(code, name, badge);
            li.appendChild(row);

            if (Array.isArray(node.children) && node.children.length > 0) {
                li.appendChild(buildList(node.children));
            }
            ul.appendChild(li);
        }
        return ul;
    };

    containerEl.appendChild(buildList(nodes));
}

/**
 * Memuat modul Perusahaan & Klien.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu company.
 * @param {object} uiContext Konteks sesi aktif termasuk menuPermissions.
 */
export async function mountCompany(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    const editFormTpl = tplDoc.querySelector('template[data-tpl="edit-form"]');

    const perms = uiContext?.menuPermissions?.company || { canRead: true, canCreate: true, canUpdate: true, canDelete: true };
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const newBtn = containerEl.querySelector('[data-action="new-company"]');
    if (newBtn) {
        newBtn.hidden = perms.canCreate === false;
    }

    const tbody = containerEl.querySelector('[data-slot="rows"]');
    const filterToggleBtn = containerEl.querySelector('[data-action="toggle-filter"]');
    const filterCountBadge = containerEl.querySelector('[data-slot="filter-count"]');
    const filterPanel = containerEl.querySelector('[data-slot="filter-panel"]');
    const resetFilterBtn = containerEl.querySelector('[data-action="reset-filter"]');

    let allCompanies = [];
    const filters = { query: '', companyType: '', status: '' };

    function updateFilterBadge() {
        const count = [filters.query, filters.companyType, filters.status].filter(Boolean).length;
        if (filterCountBadge) {
            filterCountBadge.textContent = String(count);
            filterCountBadge.hidden = count === 0;
        }
        filterToggleBtn?.classList.toggle('has-active', count > 0);
    }

    function resetFilters() {
        filters.query = '';
        filters.companyType = '';
        filters.status = '';
        filterPanel?.reset();
        updateFilterBadge();
        renderCompanies();
    }

    function renderCompanies() {
        const q = filters.query.toLowerCase();
        const filtered = allCompanies.filter((c) => {
            if (q && !`${c.companyCode || ''} ${c.name || ''}`.toLowerCase().includes(q)) {
                return false;
            }
            if (filters.companyType && c.companyType !== filters.companyType) {
                return false;
            }
            if (filters.status === 'ACTIVE' && !c.active) {
                return false;
            }
            if (filters.status === 'INACTIVE' && c.active) {
                return false;
            }
            return true;
        });

        const hasActiveFilter = Boolean(filters.query || filters.companyType || filters.status);
        if (filtered.length === 0 && hasActiveFilter) {
            renderGridState(tbody, {
                title: 'Tidak ada perusahaan yang cocok dengan filter',
                description: 'Ubah kriteria pencarian atau reset filter untuk melihat semua perusahaan.',
                actionLabel: 'Reset Filter',
                onAction: resetFilters
            });
            return;
        }

        renderList(tbody, rowTpl, filtered, (c) => ({
            ...c,
            statusLabel: c.active ? 'AKTIF' : 'NON_AKTIF'
        }));

        if (filtered.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const item = filtered[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openCompanyCrud(item.id, 'view');
                });
            });
        }
    }

    async function loadCompanies() {
        renderGridState(tbody, { title: 'Memuat daftar perusahaan...' });
        const resp = await apiFetch('/api/v1/master/companies?page=0&size=50');
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar perusahaan',
                description: 'Periksa jaringan atau coba beberapa saat lagi.',
                actionLabel: 'Coba Lagi',
                onAction: loadCompanies
            });
            showToast('Gagal memuat daftar perusahaan.', 'danger');
            return;
        }
        allCompanies = await resp.json();
        renderCompanies();
    }

    async function openCompanyCrud(companyId, initialMode = 'view') {
        let currentCompany = null;

        await openCrudFlow({
            initialMode,
            onRefreshGrid: loadCompanies,
            buildView: companyId ? async ({ switchToEdit }) => {
                const resp = await apiFetch(`/api/v1/master/companies/${companyId}`);
                if (!resp.ok) {
                    showToast('Gagal memuat detail perusahaan.', 'danger');
                    throw new Error('Gagal memuat detail perusahaan.');
                }
                const detail = await resp.json();
                currentCompany = detail.company;

                const frag = viewBodyTpl.content.cloneNode(true);
                const bodyEl = frag.querySelector('.stack-panel');

                const typeBadge = frag.querySelector('[data-field="companyType"]');
                typeBadge.textContent = currentCompany.companyType;
                applyBadge(typeBadge, currentCompany.companyType);

                const statusBadge = frag.querySelector('[data-field="statusLabel"]');
                const statusText = currentCompany.active ? 'AKTIF' : 'NON_AKTIF';
                statusBadge.textContent = statusText;
                applyBadge(statusBadge, statusText);

                renderOrgTree(frag.querySelector('[data-slot="org-tree"]'), detail.orgUnits || []);

                const actions = [];
                if (perms.canUpdate !== false) {
                    actions.push({ label: 'Edit', className: 'btn btn-primary', onClick: switchToEdit });
                }

                return {
                    title: currentCompany.name,
                    subtitle: currentCompany.companyCode,
                    bodyEl,
                    actions
                };
            } : undefined,
            buildEdit: ({ fromView }) => {
                const frag = editFormTpl.content.cloneNode(true);
                const formEl = frag.querySelector('[data-form="company"]');
                if (fromView && currentCompany) {
                    formEl.elements.companyCode.value = currentCompany.companyCode;
                    formEl.elements.companyCode.readOnly = true;
                    formEl.elements.name.value = currentCompany.name;
                    formEl.elements.companyType.value = currentCompany.companyType;
                }

                return {
                    title: fromView ? 'Edit Perusahaan' : 'Tambah Perusahaan',
                    subtitle: fromView && currentCompany ? currentCompany.companyCode : '',
                    formEl,
                    canDelete: fromView && perms.canDelete !== false && Boolean(currentCompany?.active),
                    deleteLabel: 'Nonaktifkan',
                    onSave: async (form) => {
                        const url = fromView ? `/api/v1/master/companies/${currentCompany.id}` : '/api/v1/master/companies';
                        const method = fromView ? 'PUT' : 'POST';
                        const payload = fromView
                            ? {
                                name: form.elements.name.value.trim(),
                                companyType: form.elements.companyType.value,
                                version: currentCompany.version
                            }
                            : {
                                companyCode: form.elements.companyCode.value.trim(),
                                name: form.elements.name.value.trim(),
                                companyType: form.elements.companyType.value
                            };
                        const resp = await apiFetch(url, {
                            method,
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify(payload)
                        });
                        const data = await resp.json().catch(() => ({}));
                        if (!resp.ok) {
                            const err = new Error(data.message || 'Gagal menyimpan perusahaan.');
                            err.fieldErrors = data.field_errors;
                            throw err;
                        }
                        showToast(fromView ? 'Perusahaan diperbarui.' : 'Perusahaan ditambahkan.', 'success');
                    },
                    onDelete: async () => {
                        const reason = await promptReasonDialog({
                            title: 'Nonaktifkan Perusahaan?',
                            message: `Perusahaan ${currentCompany.name} akan dinonaktifkan.`,
                            confirmText: 'Nonaktifkan',
                            variant: 'danger'
                        });
                        if (!reason) {
                            return false;
                        }
                        const resp = await apiFetch(`/api/v1/master/companies/${currentCompany.id}/deactivate`, {
                            method: 'POST',
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify({ reason })
                        });
                        if (!resp.ok) {
                            const err = await resp.json().catch(() => ({}));
                            showToast(err.message || 'Gagal menonaktifkan perusahaan.', 'danger');
                            return false;
                        }
                        showToast('Perusahaan berhasil dinonaktifkan.', 'info');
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
            filters.companyType = filterPanel.elements.companyType.value;
            filters.status = filterPanel.elements.status.value;
            updateFilterBadge();
            renderCompanies();
        });
    }

    if (resetFilterBtn) {
        resetFilterBtn.addEventListener('click', resetFilters);
    }

    if (newBtn) {
        newBtn.addEventListener('click', () => openCompanyCrud(null, 'create'));
    }

    await loadCompanies();
}
