import { mountLazyDashboard } from '../core/dashboardLoader.js';

export async function mountDashboardSystemAdmin(containerEl, tplDoc, uiContext) {
    await mountLazyDashboard(containerEl, tplDoc, uiContext, {
        roleLabel: 'SYSTEM_ADMIN',
        defaultWidgets: [
            { key: 'admin_org_summary', title: 'Entitas & Lokasi', priority: 'HIGH', menuId: 'masterOrg' },
            { key: 'admin_pending_invitations', title: 'Undangan Pending', priority: 'HIGH', menuId: 'userInvitations' },
            { key: 'admin_module_toggles', title: 'Modul Aktif', priority: 'HIGH', menuId: 'masterPolicy' },
            { key: 'admin_security_audit', title: 'Audit & Keamanan Terbaru', priority: 'LAZY', type: 'list', wide: true, menuId: 'auditLog' }
        ],
        quickLinks: [
            { label: 'Undangan Pengguna', description: 'Kelola akun & kirim ulang undangan', menuId: 'userInvitations' },
            { label: 'Master Organisasi', description: 'Perusahaan, site & kantor pajak', menuId: 'masterOrg' },
            { label: 'Kebijakan & Toggle', description: 'Module toggle, kalender & pay group', menuId: 'masterPolicy' },
            { label: 'Audit Log Sistem', description: 'Pantau seluruh aktivitas & override', menuId: 'auditLog' }
        ]
    });
}
