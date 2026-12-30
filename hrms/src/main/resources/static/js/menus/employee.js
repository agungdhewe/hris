import {
    apiFetch, clearButtonBusy, closeTopModal, confirmAction, createSearchableCombobox,
    pushModal, renderPagination, setButtonBusy, showToast
} from '../core/ui.js';
import { applyBadge, formatMaskedNik, getInitials } from '../core/format.js';
import { renderList } from '../core/template.js';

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

export async function mountEmployee(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const detailTpl = tplDoc.querySelector('template[data-tpl="detail-modal"]');
    const createTpl = tplDoc.querySelector('template[data-tpl="create-modal"]');

    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');
    const filterForm = containerEl.querySelector('[data-slot="filter-panel"]');
    const filterCountEl = containerEl.querySelector('[data-slot="filter-count"]');
    const paginationEl = containerEl.querySelector('[data-slot="pagination"]');

    let page = 0;
    let size = 20;

    function updateFilterBadge() {
        const queryVal = filterForm.elements.query.value.trim();
        const statusVal = filterForm.elements.status.value.trim();
        const activeCount = (queryVal ? 1 : 0) + (statusVal ? 1 : 0);
        filterCountEl.textContent = String(activeCount);
        filterCountEl.className = `badge ${activeCount > 0 ? 'badge-info' : 'badge-neutral'}`;
        return { queryVal: queryVal.toLowerCase(), statusVal };
    }

    async function loadGrid() {
        const { queryVal, statusVal } = updateFilterBadge();
        const resp = await apiFetch(`/api/v1/employees?page=${page}&size=${size}`);
        if (!resp.ok) {
            showToast('Gagal memuat daftar karyawan.', 'danger');
            return;
        }
        const rawItems = await resp.json();
        const items = rawItems.filter((item) => {
            const matchQuery = !queryVal
                || String(item.employeeCode || '').toLowerCase().includes(queryVal)
                || String(item.fullName || '').toLowerCase().includes(queryVal);
            const matchStatus = !statusVal || item.employmentStatus === statusVal;
            return matchQuery && matchStatus;
        });

        renderList(tbody, rowTpl, items, (item) => ({
            ...item,
            nikMaskedFormatted: formatMaskedNik(item.nikMasked),
            accountStatus: item.hasUserAccount ? 'AKTIF' : 'BELUM ADA'
        }));

        if (items.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const item = items[idx];
                renderAvatar(tr.querySelector('[data-slot="avatar"]'), item.fullName);
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openDetail(item.employmentId);
                });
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
        const resp = await apiFetch(`/api/v1/employees/${employmentId}`);
        if (!resp.ok) {
            showToast('Gagal memuat detail karyawan.', 'danger');
            return;
        }
        const detail = await resp.json();
        const frag = detailTpl.content.cloneNode(true);
        const backdrop = frag.querySelector('.modal-backdrop');

        renderAvatar(frag.querySelector('[data-slot="detail-avatar"]'), detail.fullName);
        frag.querySelector('[data-field="fullName"]').textContent = detail.fullName;
        frag.querySelector('[data-field="employeeCode"]').textContent = detail.employeeCode;

        const statusBadge = frag.querySelector('[data-field="employmentStatus"]');
        statusBadge.textContent = detail.employmentStatus;
        applyBadge(statusBadge, detail.employmentStatus);

        frag.querySelector('[data-slot="nik-val"]').textContent = formatMaskedNik(detail.nikMasked);
        frag.querySelector('[data-slot="tax-info"]').textContent = `${detail.ptkpStatus || '-'} / ${detail.taxMethod}`;
        frag.querySelector('[data-slot="email-val"]').textContent = detail.personalEmail || '-';

        // Muat foto profil lewat streaming proxy terotorisasi jika tersedia
        apiFetch(`/api/v1/employees/${detail.personId}/documents`)
            .then((docResp) => (docResp.ok ? docResp.json() : []))
            .then((docs) => {
                const photo = Array.isArray(docs)
                    ? docs.find((d) => d.docCategory === 'PROFILE_PHOTO' || d.docCategory === 'PHOTO')
                    : null;
                if (photo) {
                    renderAvatar(backdrop.querySelector('[data-slot="detail-avatar"]'), detail.fullName, photo.id);
                }
            })
            .catch(() => {
                // Abaikan jika gagal; fallback inisial tetap tampil
            });

        const unmaskBtn = frag.querySelector('[data-action="unmask-nik"]');
        unmaskBtn.addEventListener('click', async () => {
            setButtonBusy(unmaskBtn, 'Membuka...');
            try {
                const r = await apiFetch(`/api/v1/employees/${employmentId}/unmask?field=nik`, { method: 'POST' });
                if (r.ok) {
                    const data = await r.json();
                    backdrop.querySelector('[data-slot="nik-val"]').textContent = data.value;
                }
            } finally {
                clearButtonBusy(unmaskBtn);
            }
        });

        const viewFooter = frag.querySelector('[data-slot="view-footer"]');
        const inviteBtn = frag.querySelector('[data-action="invite-user"]');
        if (!detail.hasUserAccount && detail.personalEmail) {
            viewFooter.hidden = false;
            inviteBtn.hidden = false;
            inviteBtn.addEventListener('click', async () => {
                const ok = await confirmAction({
                    title: 'Undang Pengguna?',
                    message: `Kirim undangan aktivasi akun ke ${detail.personalEmail}?`
                });
                if (!ok) return;
                setButtonBusy(inviteBtn, 'Mengirim...');
                try {
                    const invResp = await apiFetch('/api/v1/admin/invitations', {
                        method: 'POST',
                        idempotencyKey: crypto.randomUUID(),
                        body: JSON.stringify({
                            personId: detail.personId,
                            email: detail.personalEmail,
                            roleCode: 'EMPLOYEE',
                            scopeType: 'OWN',
                            scopeCompanyId: detail.employerCompanyId
                        })
                    });
                    if (invResp.ok) {
                        showToast('Undangan berhasil dikirim.', 'info');
                        inviteBtn.hidden = true;
                        viewFooter.hidden = true;
                        await loadGrid();
                    } else {
                        const err = await invResp.json();
                        showToast(err.message || 'Gagal mengirim undangan.', 'danger');
                    }
                } finally {
                    clearButtonBusy(inviteBtn);
                }
            });
        }

        frag.querySelector('[data-action="close-x"]').addEventListener('click', () => closeTopModal());
        backdrop.addEventListener('click', (e) => {
            if (e.target === backdrop) {
                closeTopModal();
            }
        });
        document.body.appendChild(backdrop);
        pushModal(backdrop);
    }

    containerEl.querySelector('[data-action="toggle-filter"]').addEventListener('click', () => {
        filterForm.hidden = !filterForm.hidden;
    });

    filterForm.addEventListener('submit', (e) => {
        e.preventDefault();
        page = 0;
        loadGrid();
    });

    containerEl.querySelector('[data-action="reset-filter"]').addEventListener('click', () => {
        filterForm.reset();
        page = 0;
        loadGrid();
    });

    containerEl.querySelector('[data-action="export-csv"]').addEventListener('click', () => {
        window.location.assign('/api/v1/employees/export/csv');
    });

    containerEl.querySelector('[data-action="new-employee"]').addEventListener('click', async () => {
        const [compResp, siteResp, pgResp] = await Promise.all([
            apiFetch('/api/v1/master/companies?page=0&size=50'),
            apiFetch('/api/v1/master/sites?page=0&size=50'),
            apiFetch('/api/v1/master/pay-groups?page=0&size=50')
        ]);
        const companies = compResp.ok ? await compResp.json() : [];
        const sites = siteResp.ok ? await siteResp.json() : [];
        const payGroups = pgResp.ok ? await pgResp.json() : [];

        const frag = createTpl.content.cloneNode(true);
        const backdrop = frag.querySelector('.modal-backdrop');
        const form = frag.querySelector('[data-form="employee"]');
        const saveBtn = frag.querySelector('[data-action="save"]');

        let companyId = companies.length === 1 ? companies[0].id : null;
        let siteId = sites.length === 1 ? sites[0].id : null;
        let payGroupId = payGroups.length === 1 ? payGroups[0].id : null;

        if (uiContext && !uiContext.showCompanyPicker && companies.length === 1) {
            frag.querySelector('[data-slot="company-wrap"]').hidden = true;
        } else {
            createSearchableCombobox(frag.querySelector('[data-slot="company-combo"]'), {
                options: companies.map((c) => ({ value: c.id, label: `${c.companyCode} — ${c.name}` })),
                placeholder: 'Cari perusahaan...',
                onSelect: (opt) => { companyId = Number(opt.value); }
            });
        }

        if (uiContext && !uiContext.showSitePicker && sites.length === 1) {
            frag.querySelector('[data-slot="site-wrap"]').hidden = true;
        } else {
            createSearchableCombobox(frag.querySelector('[data-slot="site-combo"]'), {
                options: sites.map((s) => ({ value: s.id, label: `${s.siteCode} — ${s.name}` })),
                placeholder: 'Cari site...',
                onSelect: (opt) => { siteId = Number(opt.value); }
            });
        }

        createSearchableCombobox(frag.querySelector('[data-slot="paygroup-combo"]'), {
            options: payGroups.map((p) => ({ value: p.id, label: `${p.payGroupCode} — ${p.name}` })),
            placeholder: 'Cari pay group...',
            onSelect: (opt) => { payGroupId = Number(opt.value); }
        });

        let dirty = false;
        form.addEventListener('input', () => { dirty = true; });

        const submitEmployee = async () => {
            if (!companyId || !payGroupId) {
                showToast('Perusahaan dan Pay Group wajib dipilih.', 'danger');
                return;
            }
            setButtonBusy(saveBtn, 'Menyimpan...');
            try {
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
                        joinDate: form.elements.joinDate.value,
                        employmentType: 'PERMANENT',
                        rehire: false
                    })
                });
                const data = await resp.json();
                if (!resp.ok) {
                    showToast(data.message || 'Gagal menyimpan karyawan.', 'danger');
                    clearButtonBusy(saveBtn);
                    return;
                }
                dirty = false;
                await closeTopModal();
                showToast('Karyawan berhasil ditambahkan.', 'info');
                await loadGrid();
            } catch (err) {
                showToast('Koneksi bermasalah.', 'danger');
                clearButtonBusy(saveBtn);
            }
        };

        form.addEventListener('submit', (e) => {
            e.preventDefault();
            submitEmployee();
        });
        frag.querySelector('[data-action="cancel"]').addEventListener('click', () => closeTopModal());
        frag.querySelector('[data-action="close-x"]').addEventListener('click', () => closeTopModal());
        backdrop.addEventListener('click', (e) => {
            if (e.target === backdrop) {
                closeTopModal();
            }
        });

        document.body.appendChild(backdrop);
        pushModal(backdrop, {
            isDirty: () => dirty,
            saveButton: saveBtn,
            onSave: submitEmployee
        });
    });

    await loadGrid();
}
