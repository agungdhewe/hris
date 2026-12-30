import { apiFetch, clearButtonBusy, confirmAction, setButtonBusy, showToast } from '../core/ui.js';
import { formatDate } from '../core/format.js';
import { renderList } from '../core/template.js';

export async function mountUserInvitations(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const tbody = containerEl.querySelector('[data-slot="rows"]');

    async function loadInvitations() {
        const resp = await apiFetch('/api/v1/admin/invitations?page=0&size=20');
        if (!resp.ok) {
            showToast('Gagal memuat daftar undangan.', 'danger');
            return;
        }
        const items = await resp.json();
        renderList(tbody, rowTpl, items, (item) => ({
            ...item,
            expiresAt: formatDate(item.expiresAt)
        }));

        const rows = tbody.querySelectorAll('tr');
        rows.forEach((tr, idx) => {
            const item = items[idx];
            const resendBtn = tr.querySelector('[data-action="resend"]');
            const revokeBtn = tr.querySelector('[data-action="revoke"]');
            if (item.status !== 'PENDING') {
                resendBtn.disabled = true;
                revokeBtn.disabled = true;
                return;
            }
            resendBtn.addEventListener('click', () => handleResend(item.id, resendBtn));
            revokeBtn.addEventListener('click', () => handleRevoke(item.id, revokeBtn));
        });
    }

    async function handleResend(id, btn) {
        const ok = await confirmAction({
            title: 'Kirim Ulang Undangan?',
            message: 'Token undangan sebelumnya akan otomatis dinonaktifkan.'
        });
        if (!ok) return;
        setButtonBusy(btn, 'Mengirim...');
        try {
            const resp = await apiFetch(`/api/v1/admin/invitations/${id}/resend`, {
                method: 'POST',
                idempotencyKey: crypto.randomUUID()
            });
            if (!resp.ok) {
                showToast('Gagal mengirim ulang undangan.', 'danger');
                return;
            }
            showToast('Undangan berhasil dikirim ulang.', 'info');
            await loadInvitations();
        } finally {
            clearButtonBusy(btn);
        }
    }

    async function handleRevoke(id, btn) {
        const ok = await confirmAction({
            title: 'Cabut Undangan?',
            message: 'Pengguna tidak akan dapat memakai tautan undangan ini.',
            confirmText: 'Cabut',
            variant: 'danger'
        });
        if (!ok) return;
        setButtonBusy(btn, 'Mencabut...');
        try {
            const resp = await apiFetch(`/api/v1/admin/invitations/${id}/revoke`, {
                method: 'POST',
                idempotencyKey: crypto.randomUUID()
            });
            if (!resp.ok) {
                showToast('Gagal mencabut undangan.', 'danger');
                return;
            }
            showToast('Undangan berhasil dicabut.', 'info');
            await loadInvitations();
        } finally {
            clearButtonBusy(btn);
        }
    }

    await loadInvitations();
}
