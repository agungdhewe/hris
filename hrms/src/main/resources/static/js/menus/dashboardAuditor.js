import { mountLazyDashboard } from '../core/dashboardLoader.js';

/**
 * Memuat Dashboard Audit & Kepatuhan (AUDITOR, read-only) dengan lazy widget jejak audit.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML dashboard.
 * @param {object} uiContext Konteks sesi aktif.
 */
export async function mountDashboardAuditor(containerEl, tplDoc, uiContext) {
    await mountLazyDashboard(containerEl, tplDoc, uiContext, {
        roleLabel: 'AUDITOR',
        defaultWidgets: [
            { key: 'auditor_event_count', title: 'Audit Log Tercatat', priority: 'HIGH', menuId: 'auditLog' },
            { key: 'auditor_payroll_runs', title: 'Histori Payroll Run', priority: 'HIGH', menuId: 'payroll' },
            { key: 'auditor_employee_count', title: 'Data Karyawan (Masked)', priority: 'HIGH', menuId: 'employee' },
            { key: 'auditor_recent_events', title: 'Jejak Audit Terbaru & Aktivitas Sensitif', priority: 'LAZY', type: 'list', wide: true, menuId: 'auditLog' }
        ],
        quickLinks: [
            { label: 'Audit Log & Versioning', description: 'Telusuri snapshot before/after', menuId: 'auditLog' },
            { label: 'Histori Payroll', description: 'Tinjau run penggajian & PPh 21', menuId: 'payroll' },
            { label: 'Daftar Kompensasi', description: 'Audit komponen & tunjangan', menuId: 'compensation' },
            { label: 'Perusahaan & Klien', description: 'Struktur perusahaan & hierarki organisasi', menuId: 'company' }
        ]
    });
}
