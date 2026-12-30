import { mountLazyDashboard } from '../core/dashboardLoader.js';

export async function mountDashboardHrAdmin(containerEl, tplDoc, uiContext) {
    await mountLazyDashboard(containerEl, tplDoc, uiContext, {
        roleLabel: 'HR_ADMIN',
        defaultWidgets: [
            { key: 'hr_active_employees', title: 'Karyawan Aktif', priority: 'HIGH', menuId: 'employee' },
            { key: 'hr_onboarding_cases', title: 'Onboarding Berjalan', priority: 'HIGH', menuId: 'onboarding' },
            { key: 'hr_pending_leaves', title: 'Approval Cuti Pending', priority: 'HIGH', menuId: 'leave' },
            { key: 'hr_lifecycle_highlights', title: 'Prioritas Siklus Hidup & Exit Clearance', priority: 'LAZY', type: 'list', wide: true, menuId: 'exitClearance' }
        ],
        quickLinks: [
            { label: 'Manajemen Karyawan', description: 'Data karyawan, kontrak & dokumen', menuId: 'employee' },
            { label: 'Onboarding Karyawan', description: 'Pantau checklist karyawan baru', menuId: 'onboarding' },
            { label: 'Cuti & Approval', description: 'Persetujuan cuti & eskalasi HR', menuId: 'leave' },
            { label: 'Mutasi & Penempatan', description: 'Proses mutasi antar unit/lokasi', menuId: 'mutation' },
            { label: 'Exit & Clearance', description: 'Penyelesaian offboarding & aset', menuId: 'exitClearance' }
        ]
    });
}
