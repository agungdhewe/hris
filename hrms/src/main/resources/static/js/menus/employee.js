/**
 * Modul Manajemen Karyawan menggunakan lifecycle dialog terpusat (crudDialog.js).
 * Mendukung 3-layer employee (person-employment-assignment), transisi mulus Dialog View <-> Dialog Edit
 * (pembaruan penempatan efektif), unmask PII ter-audit, undangan user, tampilan operasional CLIENT_SUPERVISOR,
 * serta pengelolaan Allowed Sites dan Allowed Companies.
 */

import {
    apiFetch, clearButtonBusy, confirmAction, createSearchableCombobox,
    promptReasonDialog, renderPagination, setButtonBusy, setFieldError, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { applyBadge, formatMaskedNik, getInitials } from '../core/format.js';
import { renderGridState, renderList } from '../core/template.js';

const FULL_READ_ROLES = new Set(['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR']);

function todayIsoDate() {
    return new Date().toISOString().slice(0, 10);
}

/**
 * Merender avatar karyawan (foto profil terotorisasi jika tersedia, atau inisial nama sebagai fallback).
 *
 * @param {HTMLElement|null} avatarEl Elemen wadah avatar.
 * @param {string} fullName Nama lengkap karyawan.
 * @param {number|null} [photoDocId=null] ID dokumen foto profil di RustFS (opsional).
 */
function renderAvatar(avatarEl, fullName, photoDocId = null) {
    if (!avatarEl) {
        return;
    }
    const initials = getInitials(fullName);
    avatarEl.replaceChildren();
    if (photoDocId) {
        const img = document.createElement('img');
        img.className = 'avatar-img';
        img.alt = fullName || 'Foto profil';
        img.src = `/api/v1/employees/documents/${photoDocId}/download`;
        img.addEventListener('error', () => {
            avatarEl.textContent = initials;
        }, { once: true });
        avatarEl.appendChild(img);
    } else {
        avatarEl.textContent = initials;
    }
}

/**
 * Memuat modul Manajemen Karyawan.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu employee.
 * @param {object} uiContext Konteks sesi aktif termasuk menuPermissions & roles.
 */
export async function mountEmployee(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    const createFormTpl = tplDoc.querySelector('template[data-tpl="create-form"]');
    const editAssignmentTpl = tplDoc.querySelector('template[data-tpl="edit-assignment-form"]');

    const roles = Array.isArray(uiContext?.roles) ? uiContext.roles : [];
    const isSupervisorOnly = roles.includes('CLIENT_SUPERVISOR') && !roles.some((r) => FULL_READ_ROLES.has(r));
    const perms = uiContext?.menuPermissions?.employee || {
        canRead: true,
        canCreate: !isSupervisorOnly,
        canUpdate: !isSupervisorOnly,
        canDelete: !isSupervisorOnly
    };

    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const newEmployeeBtn = containerEl.querySelector('[data-action="new-employee"]');
    const exportCsvBtn = containerEl.querySelector('[data-action="export-csv"]');
    if (newEmployeeBtn) {
        newEmployeeBtn.hidden = isSupervisorOnly || perms.canCreate === false;
    }
    if (exportCsvBtn) {
        exportCsvBtn.hidden = isSupervisorOnly;
    }

    const tbody = containerEl.querySelector('[data-slot="rows"]');
    const filterForm = containerEl.querySelector('[data-slot="filter-panel"]');
    const filterToggleBtn = containerEl.querySelector('[data-action="toggle-filter"]');
    const filterCountEl = containerEl.querySelector('[data-slot="filter-count"]');
    const paginationEl = containerEl.querySelector('[data-slot="pagination"]');

    let page = 0;
    let size = 20;

    function updateFilterBadge() {
        const queryVal = filterForm.elements.query.value.trim();
        const statusVal = filterForm.elements.status.value.trim();
        const activeCount = (queryVal ? 1 : 0) + (statusVal ? 1 : 0);
        if (filterCountEl) {
            filterCountEl.textContent = String(activeCount);
            filterCountEl.hidden = activeCount === 0;
        }
        filterToggleBtn?.classList.toggle('has-active', activeCount > 0);
        return { queryVal: queryVal.toLowerCase(), statusVal, activeCount };
    }

    function resetFilters() {
        filterForm.reset();
        page = 0;
        loadGrid();
    }

    async function loadGrid() {
        const { queryVal, statusVal, activeCount } = updateFilterBadge();
        renderGridState(tbody, {
            title: 'Memuat data karyawan...',
            description: 'Mohon tunggu sebentar.'
        });

        const endpoint = isSupervisorOnly
            ? `/api/v1/employees/supervisor-view?page=${page}&size=${size}`
            : `/api/v1/employees?page=${page}&size=${size}${uiContext?.activeCompanyId ? `&employerCompanyId=${uiContext.activeCompanyId}` : ''}`;

        const resp = await apiFetch(endpoint);
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar karyawan',
                description: 'Periksa koneksi jaringan atau coba muat ulang.',
                actionLabel: 'Coba Lagi',
                onAction: loadGrid
            });
            showToast('Gagal memuat daftar karyawan.', 'danger');
            return;
        }

        const rawItems = await resp.json();
        const normalized = rawItems.map((item) => ({
            ...item,
            employmentStatus: item.employmentStatus || item.assignmentStatus || 'ACTIVE',
            nikMaskedFormatted: isSupervisorOnly ? 'Terbatas (Operasional)' : formatMaskedNik(item.nikMasked),
            accountStatus: isSupervisorOnly ? '-' : (item.hasUserAccount ? 'AKTIF' : 'BELUM ADA')
        }));

        const items = normalized.filter((item) => {
            const matchQuery = !queryVal
                || String(item.employeeCode || '').toLowerCase().includes(queryVal)
                || String(item.fullName || '').toLowerCase().includes(queryVal);
            const matchStatus = !statusVal || item.employmentStatus === statusVal;
            return matchQuery && matchStatus;
        });

        renderList(tbody, rowTpl, items, (item) => item, {
            emptyTitle: activeCount > 0 ? 'Tidak ada karyawan yang cocok' : 'Belum ada data karyawan',
            emptyMessage: activeCount > 0
                ? 'Ubah kata kunci pencarian atau reset filter untuk melihat seluruh daftar.'
                : 'Tambahkan karyawan baru untuk memulai pengelolaan SDM.',
            actionLabel: activeCount > 0 ? 'Reset Filter' : undefined,
            onAction: activeCount > 0 ? resetFilters : undefined
        });

        if (items.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const item = items[idx];
                renderAvatar(tr.querySelector('[data-slot="avatar"]'), item.fullName);
                const viewLink = tr.querySelector('[data-action="view"]');
                if (isSupervisorOnly) {
                    tr.classList.remove('grid-row-clickable');
                    viewLink.removeAttribute('href');
                    viewLink.classList.remove('grid-view-link');
                } else {
                    tr.addEventListener('click', (e) => {
                        if (e.target.closest('button, input, select, textarea')) {
                            return;
                        }
                        if (e.target.closest('[data-action="view"]')) {
                            e.preventDefault();
                        }
                        openDetail(item.employmentId);
                    });
                }
            });
        }

        renderPagination(paginationEl, {
            page,
            size,
            itemCount: rawItems.length,
            onPageChange: (nextPage) => {
                page = nextPage;
                loadGrid();
            },
            onSizeChange: (nextSize) => {
                size = nextSize;
                page = 0;
                loadGrid();
            }
        });
    }

    async function openDetail(employmentId) {
        let currentDetail = null;
        let companies = [];
        let sites = [];

        function renderScopeChips(container, list, labelFn, onRemove = null, chipClass = '') {
            container.replaceChildren();
            const activeRows = Array.isArray(list) ? list.filter((r) => r.active !== false) : [];
            if (activeRows.length === 0) {
                const span = document.createElement('span');
                span.className = 'text-muted';
                span.textContent = 'Tidak ada cakupan tambahan.';
                container.appendChild(span);
                return;
            }
            for (const item of activeRows) {
                const chip = document.createElement('span');
                chip.className = chipClass ? `scope-chip ${chipClass}` : 'scope-chip';
                const lbl = labelFn(item);
                const txt = document.createElement('span');
                txt.textContent = lbl;
                chip.appendChild(txt);

                if (onRemove) {
                    const rm = document.createElement('button');
                    rm.type = 'button';
                    rm.className = 'chip-remove-btn';
                    rm.setAttribute('aria-label', `Nonaktifkan ${lbl}`);
                    rm.title = `Nonaktifkan ${lbl}`;
                    rm.textContent = '×';
                    rm.addEventListener('click', () => onRemove(item, lbl));
                    chip.appendChild(rm);
                }
                container.appendChild(chip);
            }
        }

        await openCrudFlow({
            initialMode: 'view',
            onRefreshGrid: loadGrid,
            buildView: async ({ switchToEdit, closeToGrid }) => {
                const [detailResp, compResp, siteResp] = await Promise.all([
                    apiFetch(`/api/v1/employees/${employmentId}`),
                    apiFetch('/api/v1/master/companies?page=0&size=100'),
                    apiFetch('/api/v1/master/sites?page=0&size=100')
                ]);
                if (!detailResp.ok) {
                    showToast('Gagal memuat detail karyawan.', 'danger');
                    throw new Error('Gagal memuat detail karyawan.');
                }
                currentDetail = await detailResp.json();
                companies = compResp.ok ? await compResp.json() : [];
                sites = siteResp.ok ? await siteResp.json() : [];

                const frag = viewBodyTpl.content.cloneNode(true);
                const bodyEl = frag.querySelector('.stack-panel');

                const avatarEl = frag.querySelector('[data-slot="detail-avatar"]');
                renderAvatar(avatarEl, currentDetail.fullName);
                frag.querySelector('[data-field="fullName"]').textContent = currentDetail.fullName;
                frag.querySelector('[data-field="employeeCode"]').textContent = currentDetail.employeeCode;

                const statusBadge = frag.querySelector('[data-field="employmentStatus"]');
                statusBadge.textContent = currentDetail.employmentStatus;
                applyBadge(statusBadge, currentDetail.employmentStatus);
                frag.querySelector('[data-slot="emp-type-val"]').textContent = currentDetail.employmentType || '-';

                const nikValEl = frag.querySelector('[data-slot="nik-val"]');
                nikValEl.textContent = formatMaskedNik(currentDetail.nikMasked);
                frag.querySelector('[data-slot="tax-info"]').textContent =
                    `${currentDetail.ptkpStatus || '-'} / ${currentDetail.taxMethod || '-'}`;
                frag.querySelector('[data-slot="email-val"]').textContent = currentDetail.personalEmail || '-';

                apiFetch(`/api/v1/employees/${currentDetail.personId}/documents`)
                    .then((docResp) => (docResp.ok ? docResp.json() : []))
                    .then((docs) => {
                        const photo = Array.isArray(docs)
                            ? docs.find((d) => d.docCategory === 'PROFILE_PHOTO' || d.docCategory === 'PHOTO')
                            : null;
                        if (photo) {
                            renderAvatar(avatarEl, currentDetail.fullName, photo.id);
                        }
                    })
                    .catch(() => {});

                const unmaskBtn = frag.querySelector('[data-action="unmask-nik"]');
                unmaskBtn.addEventListener('click', async () => {
                    setButtonBusy(unmaskBtn, 'Membuka...');
                    try {
                        const r = await apiFetch(`/api/v1/employees/${employmentId}/unmask?field=nik`, { method: 'POST' });
                        if (r.ok) {
                            const data = await r.json();
                            nikValEl.textContent = data.value;
                            unmaskBtn.hidden = true;
                        } else {
                            showToast('Anda tidak memiliki wewenang membuka masking NIK.', 'danger');
                        }
                    } finally {
                        clearButtonBusy(unmaskBtn);
                    }
                });

                const siteMap = new Map(sites.map((s) => [s.id, s]));
                const compMap = new Map(companies.map((c) => [c.id, c]));
                const primaryComp = compMap.get(currentDetail.employerCompanyId);
                const primarySite = siteMap.get(currentDetail.siteId);

                frag.querySelector('[data-slot="primary-company-val"]').textContent = primaryComp
                    ? `${primaryComp.companyCode} — ${primaryComp.name}`
                    : `#${currentDetail.employerCompanyId}`;
                frag.querySelector('[data-slot="primary-site-val"]').textContent = primarySite
                    ? `${primarySite.siteCode} — ${primarySite.name}`
                    : (currentDetail.siteId ? `#${currentDetail.siteId}` : '-');

                const allowedSitesChips = frag.querySelector('[data-slot="allowed-sites-chips"]');
                const allowedCompaniesChips = frag.querySelector('[data-slot="allowed-companies-chips"]');

                const [asResp, acResp] = await Promise.all([
                    apiFetch(`/api/v1/employees/${employmentId}/allowed-sites`),
                    apiFetch(`/api/v1/employees/${employmentId}/allowed-companies`)
                ]);
                renderScopeChips(
                    allowedSitesChips,
                    asResp.ok ? await asResp.json() : [],
                    (r) => {
                        const s = siteMap.get(r.siteId);
                        return s ? `${s.siteCode} — ${s.name}` : `Site #${r.siteId}`;
                    },
                    null,
                    'scope-chip-site'
                );
                renderScopeChips(
                    allowedCompaniesChips,
                    acResp.ok ? await acResp.json() : [],
                    (r) => {
                        const c = compMap.get(r.companyId);
                        return c ? `${c.companyCode} — ${c.name}` : `Company #${r.companyId}`;
                    },
                    null,
                    'scope-chip-company'
                );

                const actions = [];
                if (perms.canUpdate !== false) {
                    actions.push({
                        label: 'Edit',
                        className: 'btn btn-primary',
                        onClick: switchToEdit
                    });
                }
                if (!currentDetail.hasUserAccount && currentDetail.personalEmail) {
                    actions.push({
                        label: 'Invite User',
                        className: 'btn btn-outline',
                        onClick: async (btn, peers) => {
                            const ok = await confirmAction({
                                title: 'Undang Pengguna?',
                                message: `Kirim undangan aktivasi akun ke ${currentDetail.personalEmail}?`
                            });
                            if (!ok) return;
                            setButtonBusy(btn, 'Mengirim...', peers);
                            try {
                                const invResp = await apiFetch('/api/v1/admin/invitations', {
                                    method: 'POST',
                                    idempotencyKey: crypto.randomUUID(),
                                    body: JSON.stringify({
                                        personId: currentDetail.personId,
                                        email: currentDetail.personalEmail,
                                        roleCode: 'EMPLOYEE',
                                        scopeType: 'OWN',
                                        scopeCompanyId: currentDetail.employerCompanyId
                                    })
                                });
                                if (invResp.ok) {
                                    showToast('Undangan berhasil dikirim.', 'success');
                                    await loadGrid();
                                    closeToGrid();
                                } else {
                                    const err = await invResp.json().catch(() => ({}));
                                    showToast(err.message || 'Gagal mengirim undangan.', 'danger');
                                }
                            } finally {
                                clearButtonBusy(btn);
                            }
                        }
                    });
                }

                return {
                    title: currentDetail.fullName,
                    subtitle: currentDetail.employeeCode,
                    bodyEl,
                    actions
                };
            },
            buildEdit: async () => {
                const companyIdForUnits = currentDetail.workCompanyId || currentDetail.employerCompanyId;
                const [unitResp, posResp] = await Promise.all([
                    apiFetch(`/api/v1/master/org-units?page=0&size=200&companyId=${companyIdForUnits}`),
                    apiFetch(`/api/v1/master/job-positions?page=0&size=100&companyId=${companyIdForUnits}`)
                ]);
                const units = unitResp.ok ? await unitResp.json() : [];
                const positions = posResp.ok ? await posResp.json() : [];

                const frag = editAssignmentTpl.content.cloneNode(true);
                const formEl = frag.querySelector('[data-form="employee-assignment"]');
                formEl.elements.employeeCode.value = currentDetail.employeeCode;
                formEl.elements.fullName.value = currentDetail.fullName;
                formEl.elements.validFrom.value = todayIsoDate();

                let workCompanyId = currentDetail.workCompanyId || currentDetail.employerCompanyId;
                let siteId = currentDetail.siteId || null;
                let unitId = currentDetail.unitId || null;
                let positionId = currentDetail.positionId || null;

                const workCompWrap = frag.querySelector('[data-slot="work-company-wrap"]');
                const workCompCombo = frag.querySelector('[data-slot="work-company-combo"]');
                if (companies.length <= 1) {
                    workCompWrap.hidden = true;
                } else {
                    createSearchableCombobox(workCompCombo, {
                        options: companies.map((c) => ({
                            value: c.id,
                            name: c.name,
                            code: c.companyCode,
                            active: c.active !== false
                        })),
                        placeholder: '-- Pilih Perusahaan Penempatan --',
                        unitLabel: 'perusahaan',
                        initialValue: workCompanyId,
                        onSelect: (opt) => { workCompanyId = opt ? Number(opt.value) : null; }
                    });
                }

                const editSiteCombo = frag.querySelector('[data-slot="edit-site-combo"]');
                createSearchableCombobox(editSiteCombo, {
                    options: sites.map((s) => ({
                        value: s.id,
                        name: s.name,
                        code: s.siteCode,
                        active: s.active !== false
                    })),
                    placeholder: '-- Pilih Lokasi Kerja (Site) --',
                    unitLabel: 'site',
                    initialValue: siteId,
                    onSelect: (opt) => { siteId = opt ? Number(opt.value) : null; }
                });

                createSearchableCombobox(frag.querySelector('[data-slot="edit-unit-combo"]'), {
                    options: units.map((u) => ({
                        value: u.id,
                        name: u.name,
                        code: u.unitCode,
                        active: u.active !== false
                    })),
                    placeholder: '-- Pilih Unit Organisasi (Opsional) --',
                    unitLabel: 'unit',
                    allowClear: true,
                    initialValue: unitId,
                    onSelect: (opt) => { unitId = opt ? Number(opt.value) : null; }
                });

                createSearchableCombobox(frag.querySelector('[data-slot="edit-position-combo"]'), {
                    options: positions.map((p) => ({
                        value: p.id,
                        name: p.name,
                        code: p.positionCode,
                        active: p.active !== false
                    })),
                    placeholder: '-- Pilih Jabatan (Opsional) --',
                    unitLabel: 'jabatan',
                    allowClear: true,
                    initialValue: positionId,
                    onSelect: (opt) => { positionId = opt ? Number(opt.value) : null; }
                });

                const siteMap = new Map(sites.map((s) => [s.id, s]));
                const compMap = new Map(companies.map((c) => [c.id, c]));
                const editAllowedSitesChips = frag.querySelector('[data-slot="edit-allowed-sites-chips"]');
                const editAllowedSiteComboEl = frag.querySelector('[data-slot="edit-allowed-site-combo"]');
                const editAllowedCompaniesChips = frag.querySelector('[data-slot="edit-allowed-companies-chips"]');
                const editAllowedCompanyComboEl = frag.querySelector('[data-slot="edit-allowed-company-combo"]');

                async function loadEditAllowedScopes() {
                    const [asResp, acResp] = await Promise.all([
                        apiFetch(`/api/v1/employees/${employmentId}/allowed-sites`),
                        apiFetch(`/api/v1/employees/${employmentId}/allowed-companies`)
                    ]);
                    renderScopeChips(
                        editAllowedSitesChips,
                        asResp.ok ? await asResp.json() : [],
                        (r) => {
                            const s = siteMap.get(r.siteId);
                            return s ? `${s.siteCode} — ${s.name}` : `Site #${r.siteId}`;
                        },
                        async (r, labelText) => {
                            const reason = await promptReasonDialog({
                                title: 'Nonaktifkan Allowed Site?',
                                message: `Cabut izin absensi karyawan pada ${labelText}.`,
                                confirmText: 'Nonaktifkan',
                                variant: 'danger'
                            });
                            if (!reason) return;
                            const del = await apiFetch(`/api/v1/employees/${employmentId}/allowed-sites/${r.id}/deactivate`, {
                                method: 'POST',
                                idempotencyKey: crypto.randomUUID(),
                                body: JSON.stringify({ reason })
                            });
                            if (del.ok) {
                                showToast('Allowed site dinonaktifkan.', 'info');
                                await loadEditAllowedScopes();
                            } else {
                                const err = await del.json().catch(() => ({}));
                                showToast(err.message || 'Gagal menonaktifkan allowed site.', 'danger');
                            }
                        },
                        'scope-chip-site'
                    );

                    renderScopeChips(
                        editAllowedCompaniesChips,
                        acResp.ok ? await acResp.json() : [],
                        (r) => {
                            const c = compMap.get(r.companyId);
                            return c ? `${c.companyCode} — ${c.name}` : `Company #${r.companyId}`;
                        },
                        async (r, labelText) => {
                            const reason = await promptReasonDialog({
                                title: 'Nonaktifkan Allowed Company?',
                                message: `Cabut akses multi-perusahaan untuk ${labelText}.`,
                                confirmText: 'Nonaktifkan',
                                variant: 'danger'
                            });
                            if (!reason) return;
                            const del = await apiFetch(`/api/v1/employees/${employmentId}/allowed-companies/${r.id}/deactivate`, {
                                method: 'POST',
                                idempotencyKey: crypto.randomUUID(),
                                body: JSON.stringify({ reason })
                            });
                            if (del.ok) {
                                showToast('Allowed company dinonaktifkan.', 'info');
                                await loadEditAllowedScopes();
                            } else {
                                const err = await del.json().catch(() => ({}));
                                showToast(err.message || 'Gagal menonaktifkan allowed company.', 'danger');
                            }
                        },
                        'scope-chip-company'
                    );
                }

                let pickedAllowedSiteId = null;
                const siteComboApi = createSearchableCombobox(editAllowedSiteComboEl, {
                    options: sites.map((s) => ({
                        value: s.id,
                        name: s.name,
                        code: s.siteCode,
                        active: s.active !== false
                    })),
                    placeholder: '-- Pilih Site Absensi --',
                    unitLabel: 'site',
                    onSelect: (opt) => { pickedAllowedSiteId = opt ? Number(opt.value) : null; }
                });
                const addSiteBtn = frag.querySelector('[data-action="add-allowed-site"]');
                addSiteBtn.addEventListener('click', async () => {
                    if (!pickedAllowedSiteId) {
                        setFieldError(editAllowedSiteComboEl, 'Pilih site terlebih dahulu.');
                        siteComboApi.input.focus();
                        return;
                    }
                    setButtonBusy(addSiteBtn, 'Menambah...');
                    try {
                        const addResp = await apiFetch(`/api/v1/employees/${employmentId}/allowed-sites`, {
                            method: 'POST',
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify({
                                siteId: pickedAllowedSiteId,
                                validFrom: todayIsoDate()
                            })
                        });
                        if (addResp.ok) {
                            pickedAllowedSiteId = null;
                            siteComboApi.setValue(null);
                            showToast('Allowed site ditambahkan.', 'success');
                            await loadEditAllowedScopes();
                        } else {
                            const err = await addResp.json().catch(() => ({}));
                            showToast(err.message || 'Gagal menambah allowed site.', 'danger');
                        }
                    } finally {
                        clearButtonBusy(addSiteBtn);
                    }
                });

                let pickedAllowedCompanyId = null;
                const compComboApi = createSearchableCombobox(editAllowedCompanyComboEl, {
                    options: companies.map((c) => ({
                        value: c.id,
                        name: c.name,
                        code: c.companyCode,
                        active: c.active !== false
                    })),
                    placeholder: '-- Pilih Perusahaan --',
                    unitLabel: 'perusahaan',
                    onSelect: (opt) => { pickedAllowedCompanyId = opt ? Number(opt.value) : null; }
                });
                const addCompBtn = frag.querySelector('[data-action="add-allowed-company"]');
                addCompBtn.addEventListener('click', async () => {
                    if (!pickedAllowedCompanyId) {
                        setFieldError(editAllowedCompanyComboEl, 'Pilih perusahaan terlebih dahulu.');
                        compComboApi.input.focus();
                        return;
                    }
                    setButtonBusy(addCompBtn, 'Menambah...');
                    try {
                        const addResp = await apiFetch(`/api/v1/employees/${employmentId}/allowed-companies`, {
                            method: 'POST',
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify({
                                companyId: pickedAllowedCompanyId,
                                validFrom: todayIsoDate()
                            })
                        });
                        if (addResp.ok) {
                            pickedAllowedCompanyId = null;
                            compComboApi.setValue(null);
                            showToast('Allowed company ditambahkan.', 'success');
                            await loadEditAllowedScopes();
                        } else {
                            const err = await addResp.json().catch(() => ({}));
                            showToast(err.message || 'Gagal menambah allowed company.', 'danger');
                        }
                    } finally {
                        clearButtonBusy(addCompBtn);
                    }
                });

                await loadEditAllowedScopes();

                return {
                    title: 'Edit Karyawan',
                    subtitle: currentDetail.employeeCode,
                    formEl,
                    validate: ({ setError }) => {
                        if (!siteId) {
                            setError(editSiteCombo, 'Pilih lokasi kerja (site) penempatan.');
                        }
                    },
                    onSave: async (form) => {
                        const resp = await apiFetch(`/api/v1/employees/${employmentId}/assignments`, {
                            method: 'POST',
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify({
                                workCompanyId,
                                siteId,
                                unitId,
                                positionId,
                                validFrom: form.elements.validFrom.value,
                                validTo: form.elements.validTo.value || null
                            })
                        });
                        if (!resp.ok) {
                            const err = await resp.json().catch(() => ({}));
                            const error = new Error(err.message || 'Gagal memperbarui penempatan karyawan.');
                            error.fieldErrors = err.field_errors;
                            throw error;
                        }
                        showToast('Penempatan karyawan berhasil diperbarui.', 'success');
                    }
                };
            }
        });
    }

    filterToggleBtn?.addEventListener('click', () => {
        const isOpen = filterForm.hidden;
        filterForm.hidden = !isOpen;
        filterToggleBtn.setAttribute('aria-expanded', String(isOpen));
        filterToggleBtn.classList.toggle('is-open', isOpen);
    });

    filterForm.addEventListener('submit', (e) => {
        e.preventDefault();
        page = 0;
        loadGrid();
    });

    containerEl.querySelector('[data-action="reset-filter"]').addEventListener('click', resetFilters);

    if (exportCsvBtn) {
        exportCsvBtn.addEventListener('click', () => {
            const companyQuery = uiContext?.activeCompanyId ? `?employerCompanyId=${uiContext.activeCompanyId}` : '';
            window.location.assign(`/api/v1/employees/export/csv${companyQuery}`);
        });
    }

    if (newEmployeeBtn) {
        newEmployeeBtn.addEventListener('click', async () => {
            const [compResp, siteResp, pgResp] = await Promise.all([
                apiFetch('/api/v1/master/companies?page=0&size=50'),
                apiFetch('/api/v1/master/sites?page=0&size=50'),
                apiFetch('/api/v1/master/pay-groups?page=0&size=50')
            ]);
            const companies = compResp.ok ? await compResp.json() : [];
            const sites = siteResp.ok ? await siteResp.json() : [];
            const payGroups = pgResp.ok ? await pgResp.json() : [];

            await openCrudFlow({
                initialMode: 'create',
                onRefreshGrid: loadGrid,
                buildEdit: () => {
                    const frag = createFormTpl.content.cloneNode(true);
                    const formEl = frag.querySelector('[data-form="employee-create"]');
                    formEl.elements.joinDate.value = todayIsoDate();

                    let companyId = uiContext?.activeCompanyId || (companies.length === 1 ? companies[0].id : null);
                    let siteId = sites.length === 1 ? sites[0].id : null;
                    let payGroupId = payGroups.length === 1 ? payGroups[0].id : null;

                    const compWrap = frag.querySelector('[data-slot="company-wrap"]');
                    const compComboEl = frag.querySelector('[data-slot="company-combo"]');
                    if (companies.length <= 1) {
                        compWrap.hidden = true;
                    } else {
                        createSearchableCombobox(compComboEl, {
                            options: companies.map((c) => ({
                                value: c.id,
                                name: c.name,
                                code: c.companyCode,
                                active: c.active !== false
                            })),
                            placeholder: '-- Pilih Perusahaan (Employer) --',
                            unitLabel: 'perusahaan',
                            initialValue: companyId,
                            onSelect: (opt) => { companyId = opt ? Number(opt.value) : null; }
                        });
                    }

                    const siteWrap = frag.querySelector('[data-slot="site-wrap"]');
                    const siteComboEl = frag.querySelector('[data-slot="site-combo"]');
                    if (sites.length <= 1) {
                        siteWrap.hidden = true;
                    } else {
                        createSearchableCombobox(siteComboEl, {
                            options: sites.map((s) => ({
                                value: s.id,
                                name: s.name,
                                code: s.siteCode,
                                active: s.active !== false
                            })),
                            placeholder: '-- Pilih Lokasi Kerja (Site) --',
                            unitLabel: 'site',
                            allowClear: true,
                            initialValue: siteId,
                            onSelect: (opt) => { siteId = opt ? Number(opt.value) : null; }
                        });
                    }

                    const pgComboEl = frag.querySelector('[data-slot="paygroup-combo"]');
                    createSearchableCombobox(pgComboEl, {
                        options: payGroups.map((p) => ({
                            value: p.id,
                            name: p.name,
                            code: p.payGroupCode,
                            active: p.active !== false
                        })),
                        placeholder: '-- Pilih Pay Group --',
                        unitLabel: 'pay group',
                        initialValue: payGroupId,
                        onSelect: (opt) => { payGroupId = opt ? Number(opt.value) : null; }
                    });

                    return {
                        title: 'Tambah Karyawan',
                        formEl,
                        canDelete: false,
                        validate: ({ setError }) => {
                            if (!companyId && !compWrap.hidden) {
                                setError(compComboEl, 'Perusahaan wajib dipilih.');
                            }
                            if (!payGroupId) {
                                setError(pgComboEl, 'Pay Group wajib dipilih.');
                            }
                            const nikVal = formEl.elements.nik.value.trim();
                            if (nikVal && !/^[0-9]{16}$/.test(nikVal)) {
                                setError(formEl.elements.nik, 'NIK KTP harus terdiri dari 16 digit angka.');
                            }
                        },
                        onSave: async (form) => {
                            const resp = await apiFetch('/api/v1/employees', {
                                method: 'POST',
                                idempotencyKey: crypto.randomUUID(),
                                body: JSON.stringify({
                                    employerCompanyId: companyId,
                                    siteId,
                                    payGroupId,
                                    employeeCode: form.elements.employeeCode.value.trim(),
                                    fullName: form.elements.fullName.value.trim(),
                                    nik: form.elements.nik.value.trim(),
                                    personalEmail: form.elements.personalEmail.value.trim() || null,
                                    joinDate: form.elements.joinDate.value,
                                    employmentType: form.elements.employmentType.value || 'PERMANENT',
                                    rehire: false
                                })
                            });
                            const data = await resp.json().catch(() => ({}));
                            if (!resp.ok) {
                                const error = new Error(data.message || 'Gagal menyimpan karyawan.');
                                error.fieldErrors = data.field_errors;
                                throw error;
                            }
                            showToast('Karyawan berhasil ditambahkan.', 'success');
                        }
                    };
                }
            });
        });
    }

    await loadGrid();
}
