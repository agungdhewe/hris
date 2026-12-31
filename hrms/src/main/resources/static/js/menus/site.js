/**
 * Modul menu Site / Lokasi Kerja menggunakan lifecycle dialog terpusat (crudDialog.js).
 * Menampilkan perusahaan pemilik site, timezone IANA, is_head_office, dan pengelolaan riwayat UMK.
 */

import {
    apiFetch, clearButtonBusy, createSearchableCombobox,
    promptReasonDialog, renderPagination, setButtonBusy, setFieldError, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { applyBadge, formatDate, formatDecimal } from '../core/format.js';
import { renderGridState, renderList } from '../core/template.js';

/**
 * Memuat modul Site / Lokasi Kerja.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu site.
 * @param {object} uiContext Konteks sesi aktif termasuk activeCompanyId & menuPermissions.
 */
export async function mountSite(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    const umkRowTpl = tplDoc.querySelector('template[data-tpl="umk-row"]');
    const editFormTpl = tplDoc.querySelector('template[data-tpl="edit-form"]');

    const perms = uiContext?.menuPermissions?.site || { canRead: true, canCreate: true, canUpdate: true, canDelete: true };
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const newBtn = containerEl.querySelector('[data-action="new-site"]');
    if (newBtn) {
        newBtn.hidden = perms.canCreate === false;
    }

    const tbody = containerEl.querySelector('[data-slot="rows"]');
    const paginationEl = containerEl.querySelector('[data-slot="pagination"]');
    const filterToggleBtn = containerEl.querySelector('[data-action="toggle-filter"]');
    const filterCountBadge = containerEl.querySelector('[data-slot="filter-count"]');
    const filterPanel = containerEl.querySelector('[data-slot="filter-panel"]');
    const filterCompanySlot = containerEl.querySelector('[data-slot="filter-company-combo"]');
    const resetFilterBtn = containerEl.querySelector('[data-action="reset-filter"]');

    // Daftar perusahaan yang dimiliki/diakses oleh user saat ini.
    const allowedCompanies = Array.isArray(uiContext?.allowedCompanies) ? uiContext.allowedCompanies : [];
    const allowedCompanyIds = new Set(allowedCompanies.map((c) => Number(c.id)));

    function getDefaultCompanyId() {
        const activeId = uiContext?.activeCompanyId;
        if (activeId != null && allowedCompanyIds.has(Number(activeId))) {
            return String(activeId);
        }
        return allowedCompanies.length > 0 ? String(allowedCompanies[0].id) : '';
    }

    let companies = allowedCompanies.slice();
    let companyMap = new Map(allowedCompanies.map((c) => [Number(c.id), c]));
    let allSites = [];
    let companyFilterCombo = null;
    let currentPage = 0;
    let pageSize = 10;
    const filters = { query: '', companyId: getDefaultCompanyId(), headOffice: '', status: '' };

    function populateCompanyFilter() {
        if (!filterCompanySlot) {
            return;
        }
        companyFilterCombo = createSearchableCombobox(filterCompanySlot, {
            options: allowedCompanies.map((c) => ({
                value: c.id,
                name: c.name,
                code: c.code || c.companyCode,
                active: c.active !== false
            })),
            placeholder: '-- Pilih Perusahaan --',
            unitLabel: 'perusahaan',
            initialValue: filters.companyId ? Number(filters.companyId) : null,
            onSelect: (opt) => {
                if (!opt) {
                    return;
                }
                filters.companyId = String(opt.value);
                currentPage = 0;
                renderSites();
            }
        });
    }

    function updateFilterBadge() {
        const count = [filters.query, filters.headOffice, filters.status].filter(Boolean).length;
        if (filterCountBadge) {
            filterCountBadge.textContent = String(count);
            filterCountBadge.hidden = count === 0;
        }
        filterToggleBtn?.classList.toggle('has-active', count > 0);
    }

    function resetFilters() {
        filters.query = '';
        filters.companyId = getDefaultCompanyId();
        filters.headOffice = '';
        filters.status = '';
        currentPage = 0;
        filterPanel?.reset();
        if (companyFilterCombo && filters.companyId) {
            companyFilterCombo.setValue(Number(filters.companyId));
        }
        updateFilterBadge();
        renderSites();
    }

    function renderSites() {
        const q = filters.query.toLowerCase();
        const filtered = allSites.filter((s) => {
            if (q && !`${s.siteCode || ''} ${s.name || ''} ${s.city || ''}`.toLowerCase().includes(q)) {
                return false;
            }
            if (filters.companyId && String(s.companyId) !== String(filters.companyId)) {
                return false;
            }
            if (filters.headOffice === 'YES' && !s.headOffice) {
                return false;
            }
            if (filters.headOffice === 'NO' && s.headOffice) {
                return false;
            }
            if (filters.status === 'ACTIVE' && !s.active) {
                return false;
            }
            if (filters.status === 'INACTIVE' && s.active) {
                return false;
            }
            return true;
        });

        const hasActiveFilter = Boolean(filters.query || filters.headOffice || filters.status);
        const totalItems = filtered.length;
        const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
        if (currentPage >= totalPages) {
            currentPage = totalPages - 1;
        }
        const pageItems = filtered.slice(currentPage * pageSize, (currentPage + 1) * pageSize);

        renderPagination(paginationEl, {
            page: currentPage,
            size: pageSize,
            itemCount: pageItems.length,
            totalItems,
            onPageChange: (nextPage) => {
                currentPage = nextPage;
                renderSites();
            },
            onSizeChange: (nextSize) => {
                pageSize = nextSize;
                currentPage = 0;
                renderSites();
            }
        });

        if (filtered.length === 0 && hasActiveFilter) {
            renderGridState(tbody, {
                title: 'Tidak ada site yang cocok dengan filter',
                description: 'Ubah kriteria pencarian atau reset filter untuk melihat semua lokasi kerja.',
                actionLabel: 'Reset Filter',
                onAction: resetFilters
            });
            return;
        }

        renderList(tbody, rowTpl, pageItems, (s) => ({
            ...s,
            companyName: companyMap.get(s.companyId)?.name || `#${s.companyId}`,
            city: s.city || '-',
            headOfficeLabel: s.headOffice ? 'YA' : '-',
            statusLabel: s.active ? 'AKTIF' : 'NON_AKTIF'
        }));

        if (pageItems.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const site = pageItems[idx];
                tr.addEventListener('click', (e) => {
                    if (e.target.closest('button, input, select, textarea')) {
                        return;
                    }
                    if (e.target.closest('[data-action="view"]')) {
                        e.preventDefault();
                    }
                    openSiteCrud(site, 'view');
                });
            });
        }
    }

    async function loadSites() {
        renderGridState(tbody, { title: 'Memuat daftar site...' });
        // Grid site tidak terpengaruh oleh filter perusahaan di header; muat semua site lalu batasi sesuai perusahaan milik user.
        const [compResp, siteResp] = await Promise.all([
            apiFetch('/api/v1/master/companies?page=0&size=100'),
            apiFetch('/api/v1/master/sites?page=0&size=100')
        ]);
        if (compResp.ok) {
            const fetchedCompanies = await compResp.json();
            if (allowedCompanies.length > 0) {
                companies = fetchedCompanies.filter((c) => allowedCompanyIds.has(Number(c.id)));
                if (companies.length === 0) {
                    companies = allowedCompanies.slice();
                }
            } else {
                companies = fetchedCompanies;
            }
            fetchedCompanies.forEach((c) => companyMap.set(Number(c.id), c));
        }
        if (!siteResp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar site',
                description: 'Periksa koneksi atau coba lagi.',
                actionLabel: 'Coba Lagi',
                onAction: loadSites
            });
            showToast('Gagal memuat daftar site.', 'danger');
            return;
        }
        const fetchedSites = await siteResp.json();
        allSites = allowedCompanyIds.size > 0
            ? fetchedSites.filter((s) => allowedCompanyIds.has(Number(s.companyId)))
            : fetchedSites;
        renderSites();
    }

    async function openSiteCrud(site, initialMode = 'view') {
        await openCrudFlow({
            initialMode,
            onRefreshGrid: loadSites,
            buildView: site ? async ({ switchToEdit }) => {
                const frag = viewBodyTpl.content.cloneNode(true);
                const bodyEl = frag.querySelector('.stack-panel');
                const umkTbody = frag.querySelector('[data-slot="umk-rows"]');

                frag.querySelector('[data-field="companyName"]').textContent = companyMap.get(site.companyId)?.name || `#${site.companyId}`;
                frag.querySelector('[data-field="timezone"]').textContent = site.timezone;
                frag.querySelector('[data-field="addressLabel"]').textContent = [site.city, site.address].filter(Boolean).join(' — ') || '-';

                const hoBadge = frag.querySelector('[data-field="headOfficeLabel"]');
                const hoText = site.headOffice ? 'YA' : '-';
                hoBadge.textContent = hoText;
                applyBadge(hoBadge, hoText);

                const resp = await apiFetch(`/api/v1/master/sites/${site.id}/umk`);
                if (resp.ok) {
                    const rows = await resp.json();
                    renderList(umkTbody, umkRowTpl, rows, (u) => ({
                        effectiveDateFormatted: formatDate(u.effectiveDate),
                        amountFormatted: formatDecimal(u.amount)
                    }), {
                        emptyTitle: 'Belum ada riwayat UMK',
                        emptyMessage: 'Tambahkan nilai UMK melalui tombol Edit bila diperlukan.'
                    });
                }

                const actions = [];
                if (perms.canUpdate !== false) {
                    actions.push({ label: 'Edit', className: 'btn btn-primary', onClick: switchToEdit });
                }

                return {
                    title: site.name,
                    subtitle: site.siteCode,
                    bodyEl,
                    actions
                };
            } : undefined,
            buildEdit: ({ fromView }) => {
                const frag = editFormTpl.content.cloneNode(true);
                const formEl = frag.querySelector('[data-form="site"]');
                const comboWrap = frag.querySelector('[data-slot="company-combo-wrap"]');
                const comboSlot = frag.querySelector('[data-slot="company-combo"]');
                const umkSection = frag.querySelector('[data-slot="umk-edit-section"]');
                const editUmkTbody = frag.querySelector('[data-slot="edit-umk-rows"]');
                const saveUmkBtn = frag.querySelector('[data-action="save-umk"]');

                let selectedCompanyId = site?.companyId || uiContext?.activeCompanyId || (companies.length === 1 ? companies[0].id : null);

                async function loadEditUmk() {
                    if (!site || !editUmkTbody) return;
                    const resp = await apiFetch(`/api/v1/master/sites/${site.id}/umk`);
                    if (!resp.ok) return;
                    const rows = await resp.json();
                    renderList(editUmkTbody, umkRowTpl, rows, (u) => ({
                        effectiveDateFormatted: formatDate(u.effectiveDate),
                        amountFormatted: formatDecimal(u.amount)
                    }), {
                        emptyTitle: 'Belum ada riwayat UMK',
                        emptyMessage: 'Tambahkan nilai UMK berlaku pada lokasi ini bila diperlukan.'
                    });
                }

                if (fromView && site) {
                    comboWrap.hidden = true;
                    formEl.elements.siteCode.value = site.siteCode;
                    formEl.elements.siteCode.readOnly = true;
                    formEl.elements.name.value = site.name;
                    formEl.elements.city.value = site.city || '';
                    formEl.elements.timezone.value = site.timezone;
                    formEl.elements.headOffice.checked = Boolean(site.headOffice);

                    if (umkSection) {
                        umkSection.hidden = false;
                        loadEditUmk();
                    }
                    if (saveUmkBtn) {
                        saveUmkBtn.addEventListener('click', async () => {
                            const amountInput = formEl.elements.umkAmount;
                            const dateInput = formEl.elements.umkEffectiveDate;
                            const amountVal = amountInput.value.trim();
                            const dateVal = dateInput.value.trim();
                            let valid = true;
                            if (!amountVal || Number(amountVal) < 0) {
                                setFieldError(amountInput, 'Masukkan nominal UMK yang valid.');
                                valid = false;
                            }
                            if (!dateVal) {
                                setFieldError(dateInput, 'Pilih tanggal berlaku UMK.');
                                valid = false;
                            }
                            if (!valid) {
                                return;
                            }
                            setButtonBusy(saveUmkBtn, 'Menyimpan...');
                            try {
                                const resp = await apiFetch(`/api/v1/master/sites/${site.id}/umk`, {
                                    method: 'POST',
                                    idempotencyKey: crypto.randomUUID(),
                                    body: JSON.stringify({
                                        amount: Number(amountVal),
                                        effectiveDate: dateVal
                                    })
                                });
                                if (!resp.ok) {
                                    const err = await resp.json().catch(() => ({}));
                                    showToast(err.message || 'Gagal menambah UMK.', 'danger');
                                    return;
                                }
                                amountInput.value = '';
                                dateInput.value = '';
                                showToast('Data UMK berhasil ditambahkan.', 'success');
                                await loadEditUmk();
                            } finally {
                                clearButtonBusy(saveUmkBtn);
                            }
                        });
                    }
                } else if (companies.length <= 1) {
                    comboWrap.hidden = true;
                } else {
                    createSearchableCombobox(comboSlot, {
                        options: companies.map((c) => ({
                            value: c.id,
                            name: c.name,
                            code: c.companyCode,
                            active: c.active !== false
                        })),
                        placeholder: '-- Pilih Perusahaan --',
                        unitLabel: 'perusahaan',
                        initialValue: selectedCompanyId,
                        onSelect: (opt) => { selectedCompanyId = opt ? Number(opt.value) : null; }
                    });
                }

                return {
                    title: fromView ? 'Edit Site' : 'Tambah Site',
                    subtitle: fromView && site ? site.siteCode : '',
                    formEl,
                    canDelete: fromView && perms.canDelete !== false && Boolean(site?.active),
                    deleteLabel: 'Nonaktifkan',
                    validate: ({ setError }) => {
                        if (!fromView && !selectedCompanyId) {
                            setError(comboSlot, 'Pilih perusahaan terlebih dahulu.');
                        }
                    },
                    onSave: async (form) => {
                        const url = fromView ? `/api/v1/master/sites/${site.id}` : '/api/v1/master/sites';
                        const method = fromView ? 'PUT' : 'POST';
                        const payload = fromView
                            ? {
                                name: form.elements.name.value.trim(),
                                city: form.elements.city.value.trim(),
                                timezone: form.elements.timezone.value.trim(),
                                headOffice: form.elements.headOffice.checked,
                                version: site.version
                            }
                            : {
                                companyId: selectedCompanyId,
                                siteCode: form.elements.siteCode.value.trim(),
                                name: form.elements.name.value.trim(),
                                city: form.elements.city.value.trim(),
                                timezone: form.elements.timezone.value.trim(),
                                headOffice: form.elements.headOffice.checked
                            };
                        const resp = await apiFetch(url, {
                            method,
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify(payload)
                        });
                        const data = await resp.json().catch(() => ({}));
                        if (!resp.ok) {
                            const err = new Error(data.message || 'Gagal menyimpan site.');
                            err.fieldErrors = data.field_errors;
                            throw err;
                        }
                        showToast(fromView ? 'Site diperbarui.' : 'Site berhasil ditambahkan.', 'success');
                    },
                    onDelete: async () => {
                        const reason = await promptReasonDialog({
                            title: 'Nonaktifkan Site?',
                            message: `Site ${site.name} akan dinonaktifkan.`,
                            confirmText: 'Nonaktifkan',
                            variant: 'danger'
                        });
                        if (!reason) {
                            return false;
                        }
                        const resp = await apiFetch(`/api/v1/master/sites/${site.id}/deactivate`, {
                            method: 'POST',
                            idempotencyKey: crypto.randomUUID(),
                            body: JSON.stringify({ reason })
                        });
                        if (!resp.ok) {
                            const err = await resp.json().catch(() => ({}));
                            showToast(err.message || 'Gagal menonaktifkan site.', 'danger');
                            return false;
                        }
                        showToast('Site berhasil dinonaktifkan.', 'info');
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
            filters.headOffice = filterPanel.elements.headOffice.value;
            filters.status = filterPanel.elements.status.value;
            currentPage = 0;
            updateFilterBadge();
            renderSites();
        });
    }

    function handleHeaderCompanyChanged(e) {
        if (!containerEl.isConnected) {
            window.removeEventListener('hris:company-changed', handleHeaderCompanyChanged);
            return;
        }
        const nextId = e?.detail?.activeCompanyId;
        if (nextId != null && allowedCompanyIds.has(Number(nextId))) {
            filters.companyId = String(nextId);
            currentPage = 0;
            if (companyFilterCombo) {
                companyFilterCombo.setValue(Number(nextId));
            }
            updateFilterBadge();
            renderSites();
        }
    }
    window.addEventListener('hris:company-changed', handleHeaderCompanyChanged);

    if (resetFilterBtn) {
        resetFilterBtn.addEventListener('click', resetFilters);
    }

    if (newBtn) {
        newBtn.addEventListener('click', () => openSiteCrud(null, 'create'));
    }

    populateCompanyFilter();
    updateFilterBadge();
    await loadSites();
}
