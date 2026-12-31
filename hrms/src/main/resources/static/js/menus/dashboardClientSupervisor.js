import { mountLazyDashboard } from '../core/dashboardLoader.js';

/**
 * Memuat Dashboard Supervisor Klien (CLIENT_SUPERVISOR) untuk operasional penempatan work_company.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML dashboard.
 * @param {object} uiContext Konteks sesi aktif.
 */
export async function mountDashboardClientSupervisor(containerEl, tplDoc, uiContext) {
    await mountLazyDashboard(containerEl, tplDoc, uiContext, {
        roleLabel: 'CLIENT_SUPERVISOR',
        defaultWidgets: [
            { key: 'sup_workforce_count', title: 'Personel Penempatan', priority: 'HIGH', menuId: 'employee' },
            { key: 'sup_attendance_today', title: 'Kehadiran & Lembur', priority: 'HIGH', menuId: 'attendance' },
            { key: 'sup_clearance_signoff', title: 'Sign-Off Clearance', priority: 'HIGH', menuId: 'exitClearance' },
            { key: 'sup_site_highlights', title: 'Pemantauan Penempatan & Clearance', priority: 'LAZY', type: 'list', wide: true, menuId: 'attendance' }
        ],
        quickLinks: [
            { label: 'Daftar Personel', description: 'Tampilan operasional penempatan', menuId: 'employee' },
            { label: 'Shift & Jadwal Kerja', description: 'Jadwal shift lokasi kerja', menuId: 'shift' },
            { label: 'Absensi & Lembur', description: 'Pantau kehadiran & lembur', menuId: 'attendance' },
            { label: 'Exit & Clearance', description: 'Sign-off clearance penempatan', menuId: 'exitClearance' }
        ]
    });
}
