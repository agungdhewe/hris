import { mountLazyDashboard } from '../core/dashboardLoader.js';

/**
 * Memuat Dashboard Karyawan (EMPLOYEE) dengan lazy widget shift, absensi, dan cuti pribadi.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML dashboard.
 * @param {object} uiContext Konteks sesi aktif.
 */
export async function mountDashboardEmployee(containerEl, tplDoc, uiContext) {
    await mountLazyDashboard(containerEl, tplDoc, uiContext, {
        roleLabel: 'EMPLOYEE',
        defaultWidgets: [
            { key: 'emp_shift_today', title: 'Jadwal Shift', priority: 'HIGH', menuId: 'shift' },
            { key: 'emp_attendance_summary', title: 'Absensi & Lembur', priority: 'HIGH', menuId: 'attendance' },
            { key: 'emp_leave_balance', title: 'Cuti & Izin', priority: 'HIGH', menuId: 'leave' },
            { key: 'emp_my_requests', title: 'Agenda & Status Pengajuan Saya', priority: 'LAZY', type: 'list', wide: true, menuId: 'leave' }
        ],
        quickLinks: [
            { label: 'Absensi & Lembur', description: 'Lihat rekap kehadiran pribadi', menuId: 'attendance' },
            { label: 'Cuti & Pengajuan', description: 'Ajukan & pantau status cuti', menuId: 'leave' },
            { label: 'Shift & Jadwal Kerja', description: 'Lihat jadwal shift Anda', menuId: 'shift' },
            { label: 'Profil Saya', description: 'Foto profil, password & MFA', menuId: 'profile' }
        ]
    });
}
