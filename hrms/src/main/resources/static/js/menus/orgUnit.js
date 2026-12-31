/**
 * Modul menu Struktur Organisasi & Jabatan (1 struktur hierarkis per perusahaan).
 * Menggunakan crudDialog.js untuk pembuatan Unit & Jabatan dengan validasi inline dan dirty guard.
 */

import {
    apiFetch, clearButtonBusy, createSearchableCombobox,
    promptReasonDialog, setButtonBusy, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { applyBadge } from '../core/format.js';
import { renderGridState, renderList } from '../core/template.js';

/**
 * Membangun pohon hierarki parent -> child dari daftar datar OrgUnitRow.
 *
 * @param {Array<object>} rows Daftar datar unit organisasi.
 * @returns {Array<object>} Daftar node akar beserta children-nya.
 */
function buildOrgHierarchy(rows) {
    const map = new Map();
    for (const r of rows) {
        map.set(r.id, { ...r, children: [] });
    }
    const roots = [];
    for (const node of map.values()) {
        if (node.parentUnitId && map.has(node.parentUnitId)) {
            map.get(node.parentUnitId).children.push(node);
        } else {
            roots.push(node);
        }
    }
    return roots;
}

/**
 * Memuat modul Struktur Organisasi & Jabatan.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu orgUnit.
 * @param {object} uiContext Konteks sesi aktif termasuk activeCompanyId & menuPermissions.
 */
export async function mountOrgUnit(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const posRowTpl = tplDoc.querySelector('template[data-tpl="position-row"]');
    const unitFormTpl = tplDoc.querySelector('template[data-tpl="unit-form"]');
    const posFormTpl = tplDoc.querySelector('template[data-tpl="position-form"]');

    const perms = uiContext?.menuPermissions?.orgUnit || { canRead: true, canCreate: true, canUpdate: true, canDelete: true };
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const newUnitBtn = containerEl.querySelector('[data-action="new-unit"]');
    const newPosBtn = containerEl.querySelector('[data-action="new-position"]');
    if (newUnitBtn) newUnitBtn.hidden = perms.canCreate === false;
    if (newPosBtn) newPosBtn.hidden = perms.canCreate === false;

    const treeBox = containerEl.querySelector('[data-slot="org-tree"]');
    const posTbody = containerEl.querySelector('[data-slot="position-rows"]');
    const compFilterCard = containerEl.querySelector('[data-slot="company-filter-card"]');
    const compFilterCombo = containerEl.querySelector('[data-slot="company-filter-combo"]');

    const companies = Array.isArray(uiContext?.allowedCompanies) ? uiContext.allowedCompanies : [];
    let selectedCompanyId = uiContext?.activeCompanyId || (companies[0]?.id ?? null);
    let currentUnits = [];

    if (companies.length > 1) {
        compFilterCard.hidden = false;
        createSearchableCombobox(compFilterCombo, {
            options: companies.map((c) => ({
                value: c.id,
                name: c.name,
                code: c.code || c.companyCode,
                active: c.active !== false
            })),
            placeholder: '-- Pilih Perusahaan --',
            unitLabel: 'perusahaan',
            initialValue: selectedCompanyId,
            onSelect: (opt) => {
                if (!opt) return;
                selectedCompanyId = Number(opt.value);
                loadData();
            }
        });
    }

    function renderTree(nodes) {
        treeBox.replaceChildren();
        if (!Array.isArray(nodes) || nodes.length === 0) {
            const empty = document.createElement('p');
            empty.className = 'text-muted';
            empty.textContent = 'Belum ada unit organisasi pada perusahaan ini.';
            treeBox.appendChild(empty);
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

                if (perms.canDelete !== false && node.active) {
                    const actWrap = document.createElement('span');
                    actWrap.className = 'org-tree-node-actions';
                    const delBtn = document.createElement('button');
                    delBtn.type = 'button';
                    delBtn.className = 'btn btn-danger-outline btn-sm';
                    delBtn.textContent = 'Nonaktifkan';
                    delBtn.addEventListener('click', async () => {
                        const reason = await promptReasonDialog({
                            title: 'Nonaktifkan Unit?',
                            message: `Unit ${node.name} akan dinonaktifkan.`,
                            confirmText: 'Nonaktifkan',
                            variant: 'danger'
                        });
                        if (!reason) return;
                        setButtonBusy(delBtn, 'Memproses...');
                        try {
                            const resp = await apiFetch(`/api/v1/master/org-units/${node.id}/deactivate`, {
                                method: 'POST',
                                idempotencyKey: crypto.randomUUID(),
                                body: JSON.stringify({ reason })
                            });
                            if (!resp.ok) {
                                const err = await resp.json().catch(() => ({}));
                                showToast(err.message || 'Gagal menonaktifkan unit.', 'danger');
                                return;
                            }
                            showToast('Unit organisasi dinonaktifkan.', 'info');
                            await loadData();
                        } finally {
                            clearButtonBusy(delBtn);
                        }
                    });
                    actWrap.appendChild(delBtn);
                    row.appendChild(actWrap);
                }

                li.appendChild(row);
                if (node.children.length > 0) {
                    li.appendChild(buildList(node.children));
                }
                ul.appendChild(li);
            }
            return ul;
        };

        treeBox.appendChild(buildList(nodes));
    }

    async function loadData() {
        renderGridState(posTbody, { title: 'Memuat daftar jabatan...' });
        const companyParam = selectedCompanyId ? `&companyId=${selectedCompanyId}` : '';
        const [unitResp, posResp] = await Promise.all([
            apiFetch(`/api/v1/master/org-units?page=0&size=200${companyParam}`),
            apiFetch(`/api/v1/master/job-positions?page=0&size=100${companyParam}`)
        ]);
        if (unitResp.ok) {
            currentUnits = await unitResp.json();
            renderTree(buildOrgHierarchy(currentUnits));
        } else {
            showToast('Gagal memuat struktur organisasi.', 'danger');
        }
        if (posResp.ok) {
            const positions = await posResp.json();
            renderList(posTbody, posRowTpl, positions, (p) => ({
                ...p,
                gradeCode: p.gradeCode || '-',
                statusLabel: p.active ? 'AKTIF' : 'NON_AKTIF'
            }));
        } else {
            renderGridState(posTbody, {
                title: 'Gagal memuat daftar jabatan',
                actionLabel: 'Coba Lagi',
                onAction: loadData
            });
        }
    }

    if (newUnitBtn) {
        newUnitBtn.addEventListener('click', async () => {
            if (!selectedCompanyId) {
                showToast('Pilih perusahaan terlebih dahulu.', 'danger');
                return;
            }
            await openCrudFlow({
                initialMode: 'create',
                onRefreshGrid: loadData,
                buildEdit: () => {
                    const frag = unitFormTpl.content.cloneNode(true);
                    const formEl = frag.querySelector('[data-form="unit"]');
                    let parentUnitId = null;

                    createSearchableCombobox(frag.querySelector('[data-slot="parent-combo"]'), {
                        options: currentUnits.map((u) => ({
                            value: u.id,
                            name: u.name,
                            code: u.unitCode,
                            active: u.active !== false
                        })),
                        placeholder: '-- Pilih Induk Unit (Opsional) --',
                        unitLabel: 'unit',
                        allowClear: true,
                        onSelect: (opt) => { parentUnitId = opt ? Number(opt.value) : null; }
                    });

                    return {
                        title: 'Tambah Unit Organisasi',
                        formEl,
                        onSave: async (form) => {
                            const resp = await apiFetch('/api/v1/master/org-units', {
                                method: 'POST',
                                idempotencyKey: crypto.randomUUID(),
                                body: JSON.stringify({
                                    companyId: selectedCompanyId,
                                    parentUnitId,
                                    unitCode: form.elements.unitCode.value.trim(),
                                    name: form.elements.name.value.trim()
                                })
                            });
                            const data = await resp.json().catch(() => ({}));
                            if (!resp.ok) {
                                const err = new Error(data.message || 'Gagal menambah unit.');
                                err.fieldErrors = data.field_errors;
                                throw err;
                            }
                            showToast('Unit organisasi ditambahkan.', 'success');
                        }
                    };
                }
            });
        });
    }

    if (newPosBtn) {
        newPosBtn.addEventListener('click', async () => {
            if (!selectedCompanyId) {
                showToast('Pilih perusahaan terlebih dahulu.', 'danger');
                return;
            }
            await openCrudFlow({
                initialMode: 'create',
                onRefreshGrid: loadData,
                buildEdit: () => {
                    const frag = posFormTpl.content.cloneNode(true);
                    const formEl = frag.querySelector('[data-form="position"]');

                    return {
                        title: 'Tambah Jabatan',
                        formEl,
                        onSave: async (form) => {
                            const resp = await apiFetch('/api/v1/master/job-positions', {
                                method: 'POST',
                                idempotencyKey: crypto.randomUUID(),
                                body: JSON.stringify({
                                    companyId: selectedCompanyId,
                                    positionCode: form.elements.positionCode.value.trim(),
                                    name: form.elements.name.value.trim(),
                                    gradeCode: form.elements.gradeCode.value.trim() || null
                                })
                            });
                            const data = await resp.json().catch(() => ({}));
                            if (!resp.ok) {
                                const err = new Error(data.message || 'Gagal menambah jabatan.');
                                err.fieldErrors = data.field_errors;
                                throw err;
                            }
                            showToast('Jabatan berhasil ditambahkan.', 'success');
                        }
                    };
                }
            });
        });
    }

    await loadData();
}
