/**
 * Modul Rekap Absensi Harian & Daftar Lembur (Satu Pintu).
 */

import { apiFetch, clearButtonBusy, setButtonBusy, showToast } from '../core/ui.js';
import { formatDate, formatInteger } from '../core/format.js';
import { renderGridState, renderList } from '../core/template.js';

/**
 * Memuat modul Rekap Absensi Harian & Daftar Lembur.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu attendance.
 */
export async function mountAttendance(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const sumTpl = tplDoc.querySelector('template[data-tpl="summary-row"]');
    const otTpl = tplDoc.querySelector('template[data-tpl="overtime-row"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const sumTbody = containerEl.querySelector('[data-slot="summary-rows"]');
    const otTbody = containerEl.querySelector('[data-slot="overtime-rows"]');
    const refreshBtn = containerEl.querySelector('[data-action="refresh"]');

    async function loadAttendanceData() {
        renderGridState(sumTbody, { title: 'Memuat rekap kehadiran...' });
        renderGridState(otTbody, { title: 'Memuat daftar lembur...' });

        const [sumResp, otResp] = await Promise.all([
            apiFetch('/api/v1/attendance/summaries?page=0&size=20'),
            apiFetch('/api/v1/attendance/overtimes?page=0&size=20')
        ]);

        if (sumResp.ok) {
            const items = await sumResp.json();
            renderList(sumTbody, sumTpl, items, (r) => ({
                ...r,
                shiftWorkDate: formatDate(r.shiftWorkDate),
                lateMinutes: formatInteger(r.lateMinutes ?? 0),
                earlyLeaveMinutes: formatInteger(r.earlyLeaveMinutes ?? 0),
                excessBreakMinutes: formatInteger(r.excessBreakMinutes ?? 0)
            }), {
                emptyTitle: 'Belum ada rekap kehadiran harian'
            });
        } else {
            renderGridState(sumTbody, {
                title: 'Gagal memuat rekap kehadiran',
                actionLabel: 'Coba Lagi',
                onAction: loadAttendanceData
            });
            showToast('Gagal memuat rekap kehadiran.', 'danger');
        }

        if (otResp.ok) {
            const items = await otResp.json();
            renderList(otTbody, otTpl, items, (r) => ({
                ...r,
                workDate: formatDate(r.workDate),
                minutes: formatInteger(r.minutes ?? 0)
            }), {
                emptyTitle: 'Belum ada pengajuan atau rekap lembur'
            });
        } else {
            renderGridState(otTbody, {
                title: 'Gagal memuat daftar lembur',
                actionLabel: 'Coba Lagi',
                onAction: loadAttendanceData
            });
        }
    }

    if (refreshBtn) {
        refreshBtn.addEventListener('click', async () => {
            setButtonBusy(refreshBtn, 'Memuat...');
            try {
                await loadAttendanceData();
            } finally {
                clearButtonBusy(refreshBtn);
            }
        });
    }

    await loadAttendanceData();
}
