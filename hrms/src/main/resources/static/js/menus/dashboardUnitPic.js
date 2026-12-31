import { mountLazyDashboard } from '../core/dashboardLoader.js';

/**
 * Memuat Dashboard PIC Unit (UNIT_PIC) dengan lazy widget tugas onboarding & exit clearance unit.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML dashboard.
 * @param {object} uiContext Konteks sesi aktif.
 */
export async function mountDashboardUnitPic(containerEl, tplDoc, uiContext) {
    await mountLazyDashboard(containerEl, tplDoc, uiContext, {
        roleLabel: 'UNIT_PIC',
        defaultWidgets: [
            { key: 'pic_onboarding_tasks', title: 'Tugas Onboarding Unit', priority: 'HIGH', menuId: 'onboarding' },
            { key: 'pic_exit_items', title: 'Item Exit Clearance', priority: 'HIGH', menuId: 'exitClearance' },
            { key: 'pic_unit_attendance', title: 'Kehadiran & Lembur Unit', priority: 'HIGH', menuId: 'attendance' },
            { key: 'pic_task_list', title: 'Daftar Tugas Operasional Unit', priority: 'LAZY', type: 'list', wide: true, menuId: 'onboarding' }
        ],
        quickLinks: [
            { label: 'Onboarding Karyawan', description: 'Perbarui status tugas onboarding unit', menuId: 'onboarding' },
            { label: 'Exit & Clearance', description: 'Lakukan sign-off item clearance unit', menuId: 'exitClearance' },
            { label: 'Absensi & Lembur', description: 'Lihat rekap absensi & lembur unit', menuId: 'attendance' },
            { label: 'Cuti Pribadi', description: 'Lihat pengajuan & saldo cuti Anda', menuId: 'leave' }
        ]
    });
}
