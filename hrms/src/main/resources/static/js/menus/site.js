/**
 * Modul menu Site / Lokasi Kerja menggunakan lifecycle dialog terpusat (crudDialog.js).
 * Menampilkan perusahaan pemilik site, timezone IANA, is_head_office, dan pengelolaan riwayat UMK.
 */

import {
    apiFetch, clearButtonBusy, createSearchableCombobox,
    promptReasonDialog, setButtonBusy, showToast, validateFormInline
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
    let companies = [];
    let companyMap = new Map();

    async function loadSites() {
        renderGridState(tbody, { title: 'Memuat daftar site...' });
        const companyParam = uiContext?.activeCompanyId ? `&companyId=${uiContext.activeCompanyId}` : '';
        const [compResp, siteResp] = await Promise.all([
            apiFetch('/api/v1/master/companies?page=0&size=100'),
            apiFetch(`/api/v1/master/sites?page=0&size=50${companyParam}`)
        ]);
        if (compResp.ok) {
            companies = await compResp.json();
            companyMap = new Map(companies.map((c) => [c.id, c]));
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
        const sites = await siteResp.json();
        renderList(tbody, rowTpl, sites, (s) => ({
            ...s,
            companyName: companyMap.get(s.companyId)?.name || `#${s.companyId}`,
            city: s.city || '-',
            headOfficeLabel: s.headOffice ? 'YA' : '-',
            statusLabel: s.active ? 'AKTIF' : 'NON_AKTIF'
        }));

        if (sites.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const site = sites[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openSiteCrud(site, 'view');
                });
            });
        }
    }

    async function openSiteCrud(site, initialMode = 'view') {
        await openCrudFlow({
            initialMode,
            onRefreshGrid: loadSites,
            buildView: site ? async ({ switchToEdit }) => {
                const frag = viewBodyTpl.content.cloneNode(true);
                const bodyEl = frag.querySelector('.stack-panel');
                const umkTbody = frag.querySelector('[data-slot="umk-rows"]');
                const umkForm = frag.querySelector('[data-form="umk"]');

                frag.querySelector('[data-field="companyName"]').textContent = companyMap.get(site.companyId)?.name || `#${site.companyId}`;
                frag.querySelector('[data-field="timezone"]').textContent = site.timezone;
                frag.querySelector('[data-field="addressLabel"]').textContent = [site.city, site.address].filter(Boolean).join(' — ') || '-';

                const hoBadge = frag.querySelector('[data-field="headOfficeLabel"]');
                const hoText = site.headOffice ? 'YA' : '-';
                hoBadge.textContent = hoText;
                applyBadge(hoBadge, hoText);

                async function loadUmk() {
                    const resp = await apiFetch(`/api/v1/master/sites/${site.id}/umk`);
                    if (!resp.ok) return;
                    const rows = await resp.json();
                    renderList(umkTbody, umkRowTpl, rows, (u) => ({
                        effectiveDateFormatted: formatDate(u.effectiveDate),
                        amountFormatted: formatDecimal(u.amount)
                    }), {
                        emptyTitle: 'Belum ada riwayat UMK',
                        emptyMessage: 'Tambahkan nilai UMK berlaku pada lokasi ini bila diperlukan.'
                    });
                }

                if (perms.canUpdate !== false) {
                    umkForm.hidden = false;
                    const saveUmkBtn = umkForm.querySelector('[data-action="save-umk"]');
                    umkForm.addEventListener('submit', async (e) => {
                        e.preventDefault();
                        if (!validateFormInline(umkForm)) {
                            return;
                        }
                        setButtonBusy(saveUmkBtn, 'Menyimpan...');
                        try {
                            const resp = await apiFetch(`/api/v1/master/sites/${site.id}/umk`, {
                                method: 'POST',
                                idempotencyKey: crypto.randomUUID(),
                                body: JSON.stringify({
                                    amount: Number(umkForm.elements.amount.value),
                                    effectiveDate: umkForm.elements.effectiveDate.value
                                })
                            });
                            if (!resp.ok) {
                                const err = await resp.json().catch(() => ({}));
                                showToast(err.message || 'Gagal menambah UMK.', 'danger');
                                return;
                            }
                            umkForm.reset();
                            showToast('Data UMK berhasil ditambahkan.', 'success');
                            await loadUmk();
                        } finally {
                            clearButtonBusy(saveUmkBtn);
                        }
                    });
                }

                await loadUmk();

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

                let selectedCompanyId = site?.companyId || uiContext?.activeCompanyId || (companies.length === 1 ? companies[0].id : null);

                if (fromView && site) {
                    comboWrap.hidden = true;
                    formEl.elements.siteCode.value = site.siteCode;
                    formEl.elements.siteCode.readOnly = true;
                    formEl.elements.name.value = site.name;
                    formEl.elements.city.value = site.city || '';
                    formEl.elements.timezone.value = site.timezone;
                    formEl.elements.headOffice.checked = Boolean(site.headOffice);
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
                    title: fromView ? 'Edit Site' : 'Tambah Site Baru',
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

    if (newBtn) {
        newBtn.addEventListener('click', () => openSiteCrud(null, 'create'));
    }

    await loadSites();
}
