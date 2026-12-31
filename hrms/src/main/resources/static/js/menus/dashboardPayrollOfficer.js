import { mountLazyDashboard } from '../core/dashboardLoader.js';

/**
 * Memuat Dashboard Payroll & Pajak PPh 21 (PAYROLL_OFFICER) dengan lazy widget cutoff & run penggajian.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML dashboard.
 * @param {object} uiContext Konteks sesi aktif.
 */
export async function mountDashboardPayrollOfficer(containerEl, tplDoc, uiContext) {
    await mountLazyDashboard(containerEl, tplDoc, uiContext, {
        roleLabel: 'PAYROLL_OFFICER',
        defaultWidgets: [
            { key: 'payroll_active_runs', title: 'Payroll Run Aktif', priority: 'HIGH', menuId: 'payroll' },
            { key: 'payroll_compensation_count', title: 'Komponen Kompensasi', priority: 'HIGH', menuId: 'compensation' },
            { key: 'payroll_pay_groups', title: 'Pay Group Aktif', priority: 'HIGH', menuId: 'masterPolicy' },
            { key: 'payroll_cutoff_checklist', title: 'Checklist Cutoff & PPh 21', priority: 'LAZY', type: 'list', wide: true, menuId: 'payroll' }
        ],
        quickLinks: [
            { label: 'Penggajian & PPh 21', description: 'Jalankan payroll, PPh 21 & slip gaji', menuId: 'payroll' },
            { label: 'Kompensasi & Benefit', description: 'Kelola komponen gaji karyawan', menuId: 'compensation' },
            { label: 'Absensi & Lembur', description: 'Verifikasi rekap sebelum cutoff', menuId: 'attendance' },
            { label: 'Pay Group & Kebijakan', description: 'Pengaturan tanggal cutoff & pay day', menuId: 'masterPolicy' }
        ]
    });
}
