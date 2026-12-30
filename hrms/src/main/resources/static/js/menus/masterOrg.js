import {
    apiFetch, clearButtonBusy, closeTopModal, createSearchableCombobox,
    pushModal, setButtonBusy, showToast
} from '../core/ui.js';
import { renderList } from '../core/template.js';

export async function mountMasterOrg(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const companyRowTpl = tplDoc.querySelector('template[data-tpl="company-row"]');
    const siteRowTpl = tplDoc.querySelector('template[data-tpl="site-row"]');
    const siteModalTpl = tplDoc.querySelector('template[data-tpl="site-modal"]');

    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const companyTbody = containerEl.querySelector('[data-slot="company-rows"]');
    const siteTbody = containerEl.querySelector('[data-slot="site-rows"]');

    let companies = [];

    async function loadAll() {
        const [compResp, siteResp] = await Promise.all([
            apiFetch('/api/v1/master/companies?page=0&size=50'),
            apiFetch('/api/v1/master/sites?page=0&size=50')
        ]);
        if (compResp.ok) {
            companies = await compResp.json();
            renderList(companyTbody, companyRowTpl, companies, (c) => ({
                ...c,
                statusLabel: c.active ? 'AKTIF' : 'NON_AKTIF'
            }));
        }
        if (siteResp.ok) {
            const sites = await siteResp.json();
            renderList(siteTbody, siteRowTpl, sites, (s) => ({
                ...s,
                city: s.city || '-',
                headOfficeLabel: s.headOffice ? 'YA' : '-',
                statusLabel: s.active ? 'AKTIF' : 'NON_AKTIF'
            }));
        }
    }

    containerEl.querySelector('[data-action="new-site"]').addEventListener('click', () => {
        const frag = siteModalTpl.content.cloneNode(true);
        const backdrop = frag.querySelector('.modal-backdrop');
        const form = frag.querySelector('[data-form="site"]');
        const saveBtn = frag.querySelector('[data-action="save"]');
        const comboWrap = frag.querySelector('[data-slot="company-combo-wrap"]');
        const comboSlot = frag.querySelector('[data-slot="company-combo"]');

        let selectedCompanyId = companies.length === 1 ? companies[0].id : null;
        if (uiContext && !uiContext.showCompanyPicker && companies.length === 1) {
            comboWrap.hidden = true;
        } else {
            createSearchableCombobox(comboSlot, {
                options: companies.map((c) => ({ value: c.id, label: `${c.companyCode} — ${c.name}` })),
                placeholder: 'Cari perusahaan...',
                onSelect: (opt) => { selectedCompanyId = Number(opt.value); }
            });
        }

        let dirty = false;
        form.addEventListener('input', () => { dirty = true; });

        const submitSite = async () => {
            if (!selectedCompanyId) {
                showToast('Pilih perusahaan terlebih dahulu.', 'danger');
                return;
            }
            setButtonBusy(saveBtn, 'Menyimpan...');
            try {
                const resp = await apiFetch('/api/v1/master/sites', {
                    method: 'POST',
                    idempotencyKey: crypto.randomUUID(),
                    body: JSON.stringify({
                        companyId: selectedCompanyId,
                        siteCode: form.elements.siteCode.value.trim(),
                        name: form.elements.name.value.trim(),
                        timezone: form.elements.timezone.value.trim(),
                        headOffice: false
                    })
                });
                const data = await resp.json();
                if (!resp.ok) {
                    showToast(data.message || 'Gagal menyimpan site.', 'danger');
                    clearButtonBusy(saveBtn);
                    return;
                }
                dirty = false;
                await closeTopModal();
                showToast('Site berhasil ditambahkan.', 'info');
                await loadAll();
            } catch (err) {
                showToast('Koneksi bermasalah.', 'danger');
                clearButtonBusy(saveBtn);
            }
        };

        form.addEventListener('submit', (e) => {
            e.preventDefault();
            submitSite();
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
            onSave: submitSite
        });
    });

    await loadAll();
}
