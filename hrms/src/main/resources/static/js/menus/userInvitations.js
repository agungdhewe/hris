/**
 * Modul Undangan Pengguna patuh standar Grid -> Dialog View -> Dialog Create (crudDialog.js):
 * - Grid tanpa kolom tombol aksi; klik email membuka Dialog View untuk Kirim Ulang / Cabut undangan PENDING.
 * - Dialog Create mendukung pengiriman undangan baru dengan pembatasan role sesuai menu-matrix.md (*13).
 */

import {
    apiFetch, clearButtonBusy, confirmAction, createSearchableCombobox,
    setButtonBusy, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { formatDate } from '../core/format.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

const ALL_ROLES = [
    'EMPLOYEE', 'MANAGER', 'UNIT_PIC', 'CLIENT_SUPERVISOR',
    'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR', 'SYSTEM_ADMIN'
];
const HR_ALLOWED_INVITE_ROLES = ['EMPLOYEE', 'MANAGER', 'UNIT_PIC', 'CLIENT_SUPERVISOR'];

/**
 * Memuat modul Undangan Pengguna.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu userInvitations.
 * @param {object} uiContext Konteks sesi aktif termasuk menuPermissions & roles.
 */
export async function mountUserInvitations(containerEl, tplDoc, uiContext) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');
    const inviteFormTpl = tplDoc.querySelector('template[data-tpl="invite-form"]');

    const perms = uiContext?.menuPermissions?.userInvitations || { canCreate: true, canUpdate: true, canDelete: true };
    const isSystemAdmin = Array.isArray(uiContext?.roles) && uiContext.roles.includes('SYSTEM_ADMIN');

    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const inviteBtn = containerEl.querySelector('[data-action="open-invite"]');
    if (inviteBtn) {
        inviteBtn.hidden = perms.canCreate === false;
    }

    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadInvitations() {
        renderGridState(tbody, { title: 'Memuat daftar undangan...' });
        const resp = await apiFetch('/api/v1/admin/invitations?page=0&size=30');
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat daftar undangan',
                actionLabel: 'Coba Lagi',
                onAction: loadInvitations
            });
            showToast('Gagal memuat daftar undangan.', 'danger');
            return;
        }
        const items = await resp.json();
        renderList(tbody, rowTpl, items, (item) => ({
            ...item,
            outboxStatus: item.outboxStatus || 'QUEUED',
            expiresAtFormatted: formatDate(item.expiresAt),
            roleScopeMeta: `${item.roleCode} · ${item.scopeType}`
        }));

        if (items.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const item = items[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openInviteView(item);
                });
            });
        }
    }

    async function openInviteView(item) {
        await openCrudFlow({
            initialMode: 'view',
            onRefreshGrid: loadInvitations,
            buildView: async ({ closeToGrid }) => {
                const frag = renderTemplate(viewBodyTpl, {
                    ...item,
                    outboxStatus: item.outboxStatus || 'QUEUED',
                    expiresAtFormatted: formatDate(item.expiresAt)
                });
                const bodyEl = frag.querySelector('.detail-grid');

                const actions = [];
                if (item.status === 'PENDING' && perms.canUpdate !== false) {
                    actions.push({
                        label: 'Kirim Ulang',
                        className: 'btn btn-primary',
                        onClick: async (btn, peers) => {
                            const ok = await confirmAction({
                                title: 'Kirim Ulang Undangan?',
                                message: `Token undangan lama untuk ${item.email} akan diganti dengan token baru.`
                            });
                            if (!ok) return;
                            setButtonBusy(btn, 'Mengirim...', peers);
                            try {
                                const resp = await apiFetch(`/api/v1/admin/invitations/${item.id}/resend`, {
                                    method: 'POST',
                                    idempotencyKey: crypto.randomUUID()
                                });
                                if (!resp.ok) {
                                    showToast('Gagal mengirim ulang undangan.', 'danger');
                                    return;
                                }
                                showToast('Undangan berhasil dikirim ulang.', 'success');
                                await loadInvitations();
                                closeToGrid();
                            } finally {
                                clearButtonBusy(btn);
                            }
                        }
                    });
                }
                if (item.status === 'PENDING' && perms.canDelete !== false) {
                    actions.push({
                        label: 'Cabut Undangan',
                        className: 'btn btn-danger-outline',
                        onClick: async (btn, peers) => {
                            const ok = await confirmAction({
                                title: 'Cabut Undangan?',
                                message: `Tautan aktivasi untuk ${item.email} tidak akan berlaku lagi.`,
                                confirmText: 'Cabut',
                                variant: 'danger'
                            });
                            if (!ok) return;
                            setButtonBusy(btn, 'Mencabut...', peers);
                            try {
                                const resp = await apiFetch(`/api/v1/admin/invitations/${item.id}/revoke`, {
                                    method: 'POST',
                                    idempotencyKey: crypto.randomUUID()
                                });
                                if (!resp.ok) {
                                    showToast('Gagal mencabut undangan.', 'danger');
                                    return;
                                }
                                showToast('Undangan berhasil dicabut.', 'info');
                                await loadInvitations();
                                closeToGrid();
                            } finally {
                                clearButtonBusy(btn);
                            }
                        }
                    });
                }

                return {
                    title: 'Detail Undangan Pengguna',
                    subtitle: item.email,
                    bodyEl,
                    actions
                };
            }
        });
    }

    if (inviteBtn) {
        inviteBtn.addEventListener('click', async () => {
            const companies = Array.isArray(uiContext?.allowedCompanies) ? uiContext.allowedCompanies : [];
            await openCrudFlow({
                initialMode: 'create',
                onRefreshGrid: loadInvitations,
                buildEdit: () => {
                    const frag = inviteFormTpl.content.cloneNode(true);
                    const formEl = frag.querySelector('[data-form="invite"]');
                    const roleSelect = formEl.elements.roleCode;
                    const allowedRoles = isSystemAdmin ? ALL_ROLES : HR_ALLOWED_INVITE_ROLES;
                    for (const role of allowedRoles) {
                        roleSelect.appendChild(new Option(role, role));
                    }

                    let scopeCompanyId = uiContext?.activeCompanyId || (companies[0]?.id ?? null);
                    const compWrap = frag.querySelector('[data-slot="company-wrap"]');
                    if (companies.length <= 1) {
                        compWrap.hidden = true;
                    } else {
                        createSearchableCombobox(frag.querySelector('[data-slot="company-combo"]'), {
                            options: companies.map((c) => ({
                                value: c.id,
                                name: c.name,
                                code: c.code || c.companyCode,
                                active: c.active !== false
                            })),
                            placeholder: '-- Pilih Perusahaan Cakupan --',
                            unitLabel: 'perusahaan',
                            initialValue: scopeCompanyId,
                            onSelect: (opt) => { scopeCompanyId = opt ? Number(opt.value) : null; }
                        });
                    }

                    return {
                        title: 'Undang Pengguna Baru',
                        saveLabel: 'Kirim Undangan',
                        formEl,
                        onSave: async (form) => {
                            const scopeType = form.elements.scopeType.value;
                            const resp = await apiFetch('/api/v1/admin/invitations', {
                                method: 'POST',
                                idempotencyKey: crypto.randomUUID(),
                                body: JSON.stringify({
                                    email: form.elements.email.value.trim(),
                                    roleCode: form.elements.roleCode.value,
                                    scopeType,
                                    scopeCompanyId: scopeType === 'TENANT' ? null : scopeCompanyId
                                })
                            });
                            const data = await resp.json().catch(() => ({}));
                            if (!resp.ok) {
                                const err = new Error(data.message || 'Gagal mengirim undangan.');
                                err.fieldErrors = data.field_errors;
                                throw err;
                            }
                            showToast('Undangan pengguna berhasil dikirim.', 'success');
                        }
                    };
                }
            });
        });
    }

    await loadInvitations();
}
