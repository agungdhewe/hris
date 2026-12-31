/**
 * Modul Audit Log & Versioning (Read-Only) menggunakan Dialog View terpusat (crudDialog.js).
 * Mendukung filter collapsible, ekspor CSV ter-audit, dan pemeriksaan snapshot JSON before/after.
 */

import {
    apiFetch, clearButtonBusy, renderPagination, setButtonBusy, showToast
} from '../core/ui.js';
import { openCrudFlow } from '../core/crudDialog.js';
import { formatDateTimeUtc } from '../core/format.js';
import { renderGridState, renderList, renderTemplate } from '../core/template.js';

/**
 * Memuat modul Audit Log & Versioning.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu auditLog.
 */
export async function mountAuditLog(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const rowTpl = tplDoc.querySelector('template[data-tpl="row"]');
    const viewBodyTpl = tplDoc.querySelector('template[data-tpl="view-body"]');

    containerEl.replaceChildren(pageTpl.content.cloneNode(true));
    const tbody = containerEl.querySelector('[data-slot="rows"]');
    const filterForm = containerEl.querySelector('[data-slot="filter-panel"]');
    const filterCountEl = containerEl.querySelector('[data-slot="filter-count"]');
    const paginationEl = containerEl.querySelector('[data-slot="pagination"]');
    const exportBtn = containerEl.querySelector('[data-action="export-csv"]');

    let page = 0;
    let size = 20;

    function buildQueryParams() {
        const params = new URLSearchParams();
        let activeCount = 0;
        for (const name of ['action', 'entityType', 'correlationId']) {
            const val = filterForm.elements[name].value.trim();
            if (val) {
                params.set(name, val);
                activeCount++;
            }
        }
        filterCountEl.textContent = String(activeCount);
        filterCountEl.className = `badge ${activeCount > 0 ? 'badge-info' : 'badge-neutral'}`;
        params.set('page', String(page));
        params.set('size', String(size));
        return { params, activeCount };
    }

    function resetFilters() {
        filterForm.reset();
        page = 0;
        loadLogs();
    }

    async function loadLogs() {
        const { params, activeCount } = buildQueryParams();
        renderGridState(tbody, { title: 'Memuat jejak audit...' });

        const resp = await apiFetch(`/api/v1/audit-logs?${params.toString()}`);
        if (!resp.ok) {
            renderGridState(tbody, {
                title: 'Gagal memuat audit log',
                actionLabel: 'Coba Lagi',
                onAction: loadLogs
            });
            showToast('Gagal memuat audit log.', 'danger');
            return;
        }
        const items = await resp.json();
        renderList(tbody, rowTpl, items, (item) => ({
            ...item,
            eventCodeLabel: `#${item.eventId}`,
            occurredAtFormatted: formatDateTimeUtc(item.occurredAt),
            entityLabel: item.entityId ? `${item.entityType} #${item.entityId}` : item.entityType,
            actorLabel: item.actorId ? `${item.actorType} #${item.actorId}` : item.actorType
        }), {
            emptyTitle: activeCount > 0 ? 'Tidak ada jejak audit yang cocok' : 'Belum ada jejak audit',
            actionLabel: activeCount > 0 ? 'Reset Filter' : undefined,
            onAction: activeCount > 0 ? resetFilters : undefined
        });

        if (items.length > 0) {
            tbody.querySelectorAll('tr').forEach((tr, idx) => {
                const item = items[idx];
                tr.querySelector('[data-action="view"]').addEventListener('click', (e) => {
                    e.preventDefault();
                    openViewModal(item.eventId);
                });
            });
        }

        renderPagination(paginationEl, {
            page,
            size,
            itemCount: items.length,
            onPageChange: (nextPage) => {
                page = nextPage;
                loadLogs();
            },
            onSizeChange: (nextSize) => {
                size = nextSize;
                page = 0;
                loadLogs();
            }
        });
    }

    async function openViewModal(eventId) {
        await openCrudFlow({
            initialMode: 'view',
            size: 'wide',
            buildView: async () => {
                const resp = await apiFetch(`/api/v1/audit-logs/${eventId}`);
                if (!resp.ok) {
                    showToast('Gagal memuat detail audit log.', 'danger');
                    throw new Error('Gagal memuat detail audit log.');
                }
                const detail = await resp.json();
                const frag = renderTemplate(viewBodyTpl, {
                    ...detail,
                    occurredAtFormatted: formatDateTimeUtc(detail.occurredAt),
                    entityFullLabel: `${detail.entityType} (${detail.entityId || '-'})`,
                    reason: detail.reason || '-',
                    beforeSnapshotJson: detail.beforeSnapshotJson || '-',
                    afterSnapshotJson: detail.afterSnapshotJson || '-'
                });
                return {
                    title: `Detail Audit Log — ${detail.action}`,
                    subtitle: `Event #${detail.eventId}`,
                    bodyEl: frag.querySelector('.stack-panel'),
                    actions: []
                };
            }
        });
    }

    containerEl.querySelector('[data-action="toggle-filter"]').addEventListener('click', () => {
        filterForm.hidden = !filterForm.hidden;
    });

    filterForm.addEventListener('submit', (e) => {
        e.preventDefault();
        page = 0;
        loadLogs();
    });

    containerEl.querySelector('[data-action="reset-filter"]').addEventListener('click', resetFilters);

    exportBtn.addEventListener('click', async () => {
        setButtonBusy(exportBtn, 'Mengekspor...');
        try {
            const { params } = buildQueryParams();
            const resp = await apiFetch(`/api/v1/audit-logs/export/csv?${params.toString()}`);
            if (!resp.ok) {
                showToast('Gagal mengekspor audit log.', 'danger');
                return;
            }
            const blob = await resp.blob();
            const url = URL.createObjectURL(blob);
            const a = document.createElement('a');
            a.href = url;
            a.download = 'audit-logs.csv';
            a.click();
            URL.revokeObjectURL(url);
            showToast('Export audit log selesai.', 'success');
            await loadLogs();
        } finally {
            clearButtonBusy(exportBtn);
        }
    });

    await loadLogs();
}
