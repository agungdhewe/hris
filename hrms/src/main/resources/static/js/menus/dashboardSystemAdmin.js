import { mountLazyDashboard } from '../core/dashboardLoader.js';

/**
 * Memuat Dashboard Administrator Sistem (SYSTEM_ADMIN) dengan lazy widget per prioritas.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML dashboard.
 * @param {object} uiContext Konteks sesi aktif.
 */
export async function mountDashboardSystemAdmin(containerEl, tplDoc, uiContext) {
    await mountLazyDashboard(containerEl, tplDoc, uiContext, {
        roleLabel: 'SYSTEM_ADMIN',
        defaultWidgets: [
            { key: 'admin_org_summary', title: 'Entitas & Lokasi', priority: 'HIGH', menuId: 'company' },
            { key: 'admin_pending_invitations', title: 'Undangan Pending', priority: 'HIGH', menuId: 'userInvitations' },
            { key: 'admin_module_toggles', title: 'Modul Aktif', priority: 'HIGH', menuId: 'masterPolicy' },
            { key: 'admin_security_audit', title: 'Audit & Keamanan Terbaru', priority: 'LAZY', type: 'list', wide: true, menuId: 'auditLog' }
        ],
        quickLinks: [
            { label: 'Undangan Pengguna', description: 'Kelola akun & kirim ulang undangan', menuId: 'userInvitations' },
            { label: 'Perusahaan & Klien', description: 'Entitas perusahaan & hierarki organisasi', menuId: 'company' },
            { label: 'Hak Akses Menu', description: 'Matriks izin role & menu dinamis', menuId: 'roleAccess' },
            { label: 'Audit Log Sistem', description: 'Pantau seluruh aktivitas & override', menuId: 'auditLog' }
        ]
    });
}
