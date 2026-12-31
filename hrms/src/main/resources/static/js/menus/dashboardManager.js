import { mountLazyDashboard } from '../core/dashboardLoader.js';

/**
 * Memuat Dashboard Manajer Unit (MANAGER) dengan lazy widget approval & kehadiran tim.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML dashboard.
 * @param {object} uiContext Konteks sesi aktif.
 */
export async function mountDashboardManager(containerEl, tplDoc, uiContext) {
    await mountLazyDashboard(containerEl, tplDoc, uiContext, {
        roleLabel: 'MANAGER',
        defaultWidgets: [
            { key: 'manager_pending_leaves', title: 'Approval Cuti & Izin', priority: 'HIGH', menuId: 'leave' },
            { key: 'manager_team_attendance', title: 'Absensi & Lembur Tim', priority: 'HIGH', menuId: 'attendance' },
            { key: 'manager_team_clearance', title: 'Onboarding & Exit Tim', priority: 'HIGH', menuId: 'exitClearance' },
            { key: 'manager_approval_queue', title: 'Antrean Approval & Sign-Off Tim', priority: 'LAZY', type: 'list', wide: true, menuId: 'leave' }
        ],
        quickLinks: [
            { label: 'Cuti & Approval', description: 'Setujui atau minta revisi cuti tim', menuId: 'leave' },
            { label: 'Absensi & Lembur', description: 'Pantau kehadiran & lembur unit', menuId: 'attendance' },
            { label: 'Onboarding Karyawan', description: 'Tugas onboarding anggota baru', menuId: 'onboarding' },
            { label: 'Exit & Clearance', description: 'Sign-off clearance anggota tim', menuId: 'exitClearance' },
            { label: 'Karier & Mutasi', description: 'Riwayat karier & mutasi tim', menuId: 'career' }
        ]
    });
}
