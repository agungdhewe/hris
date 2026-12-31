/**
 * Orkestrator App-Shell HRMS (ui-shell-standards.md & menu-matrix.md):
 * - Memuat konteks sesi (/api/v1/ui/context), identitas header pojok kanan, dan company switcher adaptif.
 * - Mengelola 3-zona sidebar sticky (live search + Dashboard, grup menu tersaring Dynamic RBAC & module_toggle, Logout).
 * - Mendukung mini-sidebar collapsible (68px pada >= 1200px) & offcanvas drawer (< 1200px) beserta keyboard Esc.
 * - Melakukan lazy-load 1-ke-1 pasangan /views/menus/<id>.html & ../menus/<id>.js.
 */

import { apiFetch, confirmAction, createSearchableCombobox, showToast } from './ui.js';
import { getInitials } from './format.js';

const SVG_NS = 'http://www.w3.org/2000/svg';

const ROLE_DASHBOARD_PRIORITY = [
    { role: 'SYSTEM_ADMIN', id: 'dashboardSystemAdmin' },
    { role: 'HR_ADMIN', id: 'dashboardHrAdmin' },
    { role: 'PAYROLL_OFFICER', id: 'dashboardPayrollOfficer' },
    { role: 'AUDITOR', id: 'dashboardAuditor' },
    { role: 'MANAGER', id: 'dashboardManager' },
    { role: 'UNIT_PIC', id: 'dashboardUnitPic' },
    { role: 'CLIENT_SUPERVISOR', id: 'dashboardClientSupervisor' },
    { role: 'EMPLOYEE', id: 'dashboardEmployee' }
];

/**
 * Memilih dashboard default berdasarkan urutan prioritas role tertinggi yang dimiliki user.
 *
 * @param {object} ctx Konteks UI dari /api/v1/ui/context.
 * @returns {{ id: string, label: string, icon: string }} Item menu dashboard role yang sesuai.
 */
function resolveDashboardItem(ctx) {
    const userRoles = Array.isArray(ctx?.roles) ? ctx.roles : [];
    const matched = ROLE_DASHBOARD_PRIORITY.find((entry) => userRoles.includes(entry.role));
    return {
        id: matched ? matched.id : 'dashboardEmployee',
        label: 'Dashboard',
        icon: 'dashboard'
    };
}

const MENU_GROUPS = [
    {
        title: 'Karyawan & Siklus Hidup',
        items: [
            {
                id: 'employee', label: 'Manajemen Karyawan', module: 'employee', icon: 'users',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR', 'CLIENT_SUPERVISOR']
            },
            {
                id: 'onboarding', label: 'Onboarding Karyawan', module: 'onboarding', icon: 'user-plus',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'MANAGER', 'UNIT_PIC']
            },
            {
                id: 'career', label: 'Karier & Promosi', module: 'career', icon: 'trending-up',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'MANAGER']
            },
            {
                id: 'mutation', label: 'Mutasi & Penempatan', module: 'mutation', icon: 'repeat',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'MANAGER']
            },
            {
                id: 'disciplinary', label: 'Surat Peringatan (SP)', module: 'disciplinary', icon: 'alert-triangle',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN']
            },
            {
                id: 'exitClearance', label: 'Exit & Clearance', module: 'exit-clearance', icon: 'log-out',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'MANAGER', 'UNIT_PIC', 'CLIENT_SUPERVISOR']
            }
        ]
    },
    {
        title: 'Waktu & Kehadiran',
        items: [
            {
                id: 'shift', label: 'Shift & Jadwal Kerja', module: 'shift', icon: 'clock',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR', 'CLIENT_SUPERVISOR', 'EMPLOYEE']
            },
            {
                id: 'attendance', label: 'Absensi & Lembur', module: 'attendance', icon: 'calendar-check',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR', 'MANAGER', 'UNIT_PIC', 'CLIENT_SUPERVISOR', 'EMPLOYEE']
            },
            {
                id: 'leave', label: 'Cuti & Approval', module: 'leave', icon: 'calendar',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR', 'MANAGER', 'UNIT_PIC', 'CLIENT_SUPERVISOR', 'EMPLOYEE']
            }
        ]
    },
    {
        title: 'Kompensasi & Payroll',
        items: [
            {
                id: 'compensation', label: 'Kompensasi & Benefit', module: 'compensation-benefit', icon: 'wallet',
                roles: ['SYSTEM_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR']
            },
            {
                id: 'payroll', label: 'Penggajian & Pajak PPh 21', module: 'payroll', icon: 'banknote',
                roles: ['SYSTEM_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR']
            }
        ]
    },
    {
        title: 'Master & Sistem',
        items: [
            {
                id: 'company', label: 'Perusahaan', module: 'master-policy', icon: 'building',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR']
            },
            {
                id: 'site', label: 'Site / Lokasi Kerja', module: 'master-policy', icon: 'map-pin',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR']
            },
            {
                id: 'orgUnit', label: 'Struktur Organisasi', module: 'master-policy', icon: 'git-branch',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR']
            },
            {
                id: 'jobPosition', label: 'Jabatan', module: 'master-policy', icon: 'briefcase',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR']
            },
            {
                id: 'masterPolicy', label: 'Kalender, Pay Group & Kebijakan', module: 'master-policy', icon: 'sliders',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR']
            },
            {
                id: 'userInvitations', label: 'Undangan Pengguna', module: 'master-policy', icon: 'mail',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN']
            },
            {
                id: 'roleAccess', label: 'Hak Akses Menu', module: 'master-policy', icon: 'key',
                roles: ['SYSTEM_ADMIN']
            },
            {
                id: 'auditLog', label: 'Audit Log & Versioning', module: 'audit-versioning', icon: 'shield',
                roles: ['SYSTEM_ADMIN', 'HR_ADMIN', 'PAYROLL_OFFICER', 'AUDITOR']
            }
        ]
    }
];

const ICON_PATHS = {
    'users': ['M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2', 'M9 7a4 4 0 1 0 0 .01', 'M23 21v-2a4 4 0 0 0-3-3.87', 'M16 3.13a4 4 0 0 1 0 7.75'],
    'user-plus': ['M16 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2', 'M8.5 7a4 4 0 1 0 0 .01', 'M20 8v6', 'M23 11h-6'],
    'trending-up': ['M23 6l-9.5 9.5-5-5L1 18', 'M17 6h6v6'],
    'repeat': ['M17 1l4 4-4 4', 'M3 11V9a4 4 0 0 1 4-4h14', 'M7 23l-4-4 4-4', 'M21 13v2a4 4 0 0 1-4 4H3'],
    'alert-triangle': ['M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z', 'M12 9v4', 'M12 17h.01'],
    'log-out': ['M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4', 'M16 17l5-5-5-5', 'M21 12H9'],
    'clock': ['M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z', 'M12 6v6l4 2'],
    'calendar-check': ['M19 4H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2z', 'M16 2v4', 'M8 2v4', 'M3 10h18', 'M9 16l2 2 4-4'],
    'calendar': ['M19 4H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2z', 'M16 2v4', 'M8 2v4', 'M3 10h18'],
    'wallet': ['M21 12V7H5a2 2 0 0 1 0-4h14v4', 'M3 5v14a2 2 0 0 0 2 2h16v-5', 'M18 12a2 2 0 0 0 0 4h4v-4h-4z'],
    'banknote': ['M2 6h20v12H2z', 'M12 12a2 2 0 1 0 0 .01', 'M6 12h.01', 'M18 12h.01'],
    'building': ['M3 21h18', 'M5 21V7l8-4v18', 'M19 21V11l-6-4', 'M9 9v.01', 'M9 12v.01', 'M9 15v.01', 'M9 18v.01'],
    'map-pin': ['M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0 1 18 0z', 'M12 7a3 3 0 1 0 0 .01'],
    'git-branch': ['M6 3v12', 'M18 9a3 3 0 1 0 0 .01', 'M6 15a3 3 0 1 0 0 .01', 'M18 9a9 9 0 0 1-9 9'],
    'briefcase': ['M2 7h20v14H2z', 'M16 21V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16'],
    'key': ['M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.778 7.778 5.5 5.5 0 0 1 7.777-7.777zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4'],
    'sliders': ['M4 21v-7', 'M4 10V3', 'M12 21v-9', 'M12 8V3', 'M20 21v-5', 'M20 12V3', 'M1 14h6', 'M9 8h6', 'M17 16h6'],
    'mail': ['M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2z', 'M22 6l-10 7L2 6'],
    'shield': ['M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z'],
    'dashboard': ['M3 3h7v7H3z', 'M14 3h7v7h-7z', 'M14 14h7v7h-7z', 'M3 14h7v7H3z'],
    'user': ['M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2', 'M12 7a4 4 0 1 0 0 .01']
};

const sidebarEl = document.getElementById('sidebar-nav');
const sidebarDrawerEl = document.getElementById('app-sidebar');
const sidebarBackdropEl = document.getElementById('sidebar-backdrop');
const sidebarToggleBtn = document.getElementById('sidebar-toggle-btn');
const sidebarCollapseBtn = document.getElementById('sidebar-collapse-btn');
const sidebarSearchInput = document.getElementById('sidebar-search-input');
const sidebarDashboardBtn = document.getElementById('sidebar-dashboard-btn');
const sidebarLogoutForm = document.getElementById('sidebar-logout-form');
const footerVersionEl = document.getElementById('footer-version-info');
const profileNavBtn = document.getElementById('profile-nav-btn');
const userNameEl = document.getElementById('navbar-user-name');
const userAvatarEl = document.getElementById('navbar-user-avatar');
const appTitleEl = document.getElementById('navbar-app-title');
const appVersionEl = document.getElementById('navbar-app-version');
const companySwitcherBtn = document.getElementById('company-switcher-btn');
const companySwitcherLabel = document.getElementById('company-switcher-label');
const companySwitcherChevron = document.getElementById('company-switcher-chevron');
const companySwitcherPopover = document.getElementById('company-switcher-popover');
const companySwitcherCombo = document.getElementById('company-switcher-combo');
const contentEl = document.getElementById('app-content');

let uiContext = null;
let activeMenuItem = null;

function createNavIcon(iconKey) {
    const svg = document.createElementNS(SVG_NS, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('width', '16');
    svg.setAttribute('height', '16');
    svg.setAttribute('fill', 'none');
    svg.setAttribute('stroke', 'currentColor');
    svg.setAttribute('stroke-width', '2');
    svg.setAttribute('stroke-linecap', 'round');
    svg.setAttribute('stroke-linejoin', 'round');
    svg.setAttribute('aria-hidden', 'true');

    const paths = ICON_PATHS[iconKey] || ICON_PATHS.shield;
    for (const d of paths) {
        const path = document.createElementNS(SVG_NS, 'path');
        path.setAttribute('d', d);
        svg.appendChild(path);
    }
    return svg;
}

function setSidebarOpen(open) {
    if (!sidebarDrawerEl || !sidebarBackdropEl || !sidebarToggleBtn) {
        return;
    }
    sidebarDrawerEl.classList.toggle('is-open', open);
    sidebarBackdropEl.classList.toggle('is-open', open);
    sidebarToggleBtn.setAttribute('aria-expanded', String(open));
}

if (sidebarToggleBtn) {
    sidebarToggleBtn.addEventListener('click', () => {
        setSidebarOpen(!sidebarDrawerEl.classList.contains('is-open'));
    });
}

if (sidebarBackdropEl) {
    sidebarBackdropEl.addEventListener('click', () => setSidebarOpen(false));
}

// Mini-sidebar mode (68px) khusus desktop >= 1200px dengan persistensi localStorage.
const SIDEBAR_COLLAPSE_KEY = 'hris_sidebar_collapsed';
if (sidebarCollapseBtn) {
    try {
        const collapsed = localStorage.getItem(SIDEBAR_COLLAPSE_KEY) === 'true';
        document.body.classList.toggle('is-sidebar-collapsed', collapsed);
        sidebarCollapseBtn.setAttribute('aria-pressed', String(collapsed));
    } catch {
        // Abaikan jika storage diblokir
    }
    sidebarCollapseBtn.addEventListener('click', () => {
        const next = !document.body.classList.contains('is-sidebar-collapsed');
        document.body.classList.toggle('is-sidebar-collapsed', next);
        sidebarCollapseBtn.setAttribute('aria-pressed', String(next));
        try {
            localStorage.setItem(SIDEBAR_COLLAPSE_KEY, String(next));
        } catch {
            // Abaikan jika storage diblokir
        }
    });
}

if (sidebarLogoutForm) {
    sidebarLogoutForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const ok = await confirmAction({
            title: 'Logout dari HRMS?',
            message: 'Sesi aktif Anda akan diakhiri.',
            confirmText: 'Logout',
            variant: 'danger'
        });
        if (ok) {
            sidebarLogoutForm.submit();
        }
    });
}

function setActiveNav(menuId) {
    if (profileNavBtn) {
        profileNavBtn.classList.toggle('is-active', menuId === 'profile');
    }
    if (sidebarDashboardBtn) {
        const isDash = typeof menuId === 'string' && menuId.startsWith('dashboard');
        sidebarDashboardBtn.classList.toggle('is-active', isDash);
        if (isDash) {
            sidebarDashboardBtn.setAttribute('aria-current', 'page');
        } else {
            sidebarDashboardBtn.removeAttribute('aria-current');
        }
    }
    if (sidebarEl) {
        sidebarEl.querySelectorAll('.sidebar-link').forEach((btn) => {
            const isMatch = btn.dataset.menuId === menuId;
            btn.classList.toggle('is-active', isMatch);
            if (isMatch) {
                btn.setAttribute('aria-current', 'page');
            } else {
                btn.removeAttribute('aria-current');
            }
        });
    }
}

/**
 * Memuat pasangan template HTML & ES Module menu secara on-demand (lazy load per menu).
 *
 * @param {{ id: string, label: string, icon?: string }} item Definisi menu yang akan dibuka.
 */
async function loadMenu(item) {
    activeMenuItem = item;
    setActiveNav(item.id);
    setSidebarOpen(false);
    closeCompanyPopover();

    try {
        const [tplResp, mod] = await Promise.all([
            fetch(`/views/menus/${item.id}.html`, { credentials: 'same-origin' }),
            import(`../menus/${item.id}.js`)
        ]);
        if (!tplResp.ok) {
            showToast('Gagal memuat tampilan menu.', 'danger');
            return;
        }
        const html = await tplResp.text();
        const doc = new DOMParser().parseFromString(html, 'text/html');
        const mountFnName = `mount${item.id.charAt(0).toUpperCase()}${item.id.slice(1)}`;
        if (typeof mod[mountFnName] === 'function') {
            contentEl.scrollTop = 0;
            await mod[mountFnName](contentEl, doc, uiContext);
            const heading = contentEl.querySelector('.menu-header h1');
            if (heading && !heading.querySelector('svg')) {
                const iconKey = item.icon
                    || (item.id.startsWith('dashboard') ? 'dashboard' : (item.id === 'profile' ? 'user' : 'shield'));
                const titleText = heading.textContent;
                heading.classList.add('menu-title-with-icon');
                heading.replaceChildren(createNavIcon(iconKey), document.createTextNode(titleText));
            }
        }
    } catch {
        showToast('Terjadi kesalahan saat membuka menu.', 'danger');
    }
}

/**
 * Menyaring visibilitas item menu sidebar berdasarkan module_toggle (fitur aktif)
 * dan role user sesuai matrix wewenang (proteksi akhir tetap ditegakkan di backend).
 *
 * @param {{ id: string, module: string, roles?: string[] }} item Item menu sidebar.
 * @param {object} ctx Konteks UI sesi aktif.
 * @returns {boolean} True jika item boleh ditampilkan di sidebar.
 */
function isMenuAllowed(item, ctx) {
    if (ctx?.enabledModules?.[item.module] === false) {
        return false;
    }
    if (ctx?.menuPermissions && typeof ctx.menuPermissions === 'object') {
        const perm = ctx.menuPermissions[item.id];
        if (perm) {
            return perm.canRead === true;
        }
        return false;
    }
    const userRoles = Array.isArray(ctx?.roles) ? ctx.roles : [];
    if (userRoles.length > 0 && Array.isArray(item.roles)) {
        return item.roles.some((r) => userRoles.includes(r));
    }
    return true;
}

function renderSidebarMenus(rawQuery = '') {
    if (!sidebarEl || !uiContext) {
        return;
    }
    const query = rawQuery.trim().toLowerCase();
    sidebarEl.replaceChildren();
    let totalMatched = 0;

    for (const group of MENU_GROUPS) {
        const visibleItems = group.items.filter((item) => {
            if (!isMenuAllowed(item, uiContext)) {
                return false;
            }
            return !query || item.label.toLowerCase().includes(query);
        });
        if (visibleItems.length === 0) {
            continue;
        }

        totalMatched += visibleItems.length;
        const section = document.createElement('div');
        section.className = 'sidebar-group';

        const heading = document.createElement('div');
        heading.className = 'sidebar-group-title';
        heading.textContent = group.title;
        section.appendChild(heading);

        const groupItemsWrap = document.createElement('div');
        groupItemsWrap.className = 'sidebar-group-items';

        for (const item of visibleItems) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'sidebar-link';
            btn.dataset.menuId = item.id;
            btn.title = item.label;
            if (activeMenuItem && item.id === activeMenuItem.id) {
                btn.classList.add('is-active');
                btn.setAttribute('aria-current', 'page');
            }

            const icon = createNavIcon(item.icon);
            const label = document.createElement('span');
            label.className = 'sidebar-link-label';
            label.textContent = item.label;

            btn.append(icon, label);
            btn.addEventListener('click', () => loadMenu(item));
            groupItemsWrap.appendChild(btn);
        }

        section.appendChild(groupItemsWrap);
        sidebarEl.appendChild(section);
    }

    if (totalMatched === 0 && query) {
        const emptyBox = document.createElement('div');
        emptyBox.className = 'sidebar-search-empty';

        const msg = document.createElement('p');
        msg.textContent = 'Menu tidak ditemukan.';

        const resetBtn = document.createElement('button');
        resetBtn.type = 'button';
        resetBtn.className = 'btn btn-outline btn-sm';
        resetBtn.textContent = 'Reset Pencarian';
        resetBtn.addEventListener('click', () => {
            if (sidebarSearchInput) {
                sidebarSearchInput.value = '';
                sidebarSearchInput.focus();
            }
            renderSidebarMenus('');
        });

        emptyBox.append(msg, resetBtn);
        sidebarEl.appendChild(emptyBox);
    }
}

if (sidebarSearchInput) {
    sidebarSearchInput.addEventListener('input', () => {
        renderSidebarMenus(sidebarSearchInput.value);
    });
    sidebarSearchInput.addEventListener('keydown', (e) => {
        if (e.key === 'Escape' && sidebarSearchInput.value) {
            e.preventDefault();
            e.stopPropagation();
            sidebarSearchInput.value = '';
            renderSidebarMenus('');
        }
    });
}

if (sidebarDashboardBtn) {
    sidebarDashboardBtn.addEventListener('click', () => {
        loadMenu(resolveDashboardItem(uiContext));
    });
}

window.addEventListener('hris:navigate-menu', (e) => {
    const targetId = e.detail?.menuId;
    if (!targetId) {
        return;
    }
    if (targetId === 'dashboard') {
        loadMenu(resolveDashboardItem(uiContext));
        return;
    }
    if (targetId === 'profile') {
        loadMenu({ id: 'profile', label: 'Profil Saya', icon: 'user' });
        return;
    }
    for (const group of MENU_GROUPS) {
        const found = group.items.find((item) => item.id === targetId);
        if (found) {
            loadMenu(found);
            return;
        }
    }
});

function closeCompanyPopover() {
    if (companySwitcherPopover && companySwitcherBtn) {
        companySwitcherPopover.hidden = true;
        companySwitcherBtn.setAttribute('aria-expanded', 'false');
    }
}

function setupCompanySwitcher(ctx) {
    const companies = Array.isArray(ctx.allowedCompanies) ? ctx.allowedCompanies : [];
    const activeCompany = companies.find((c) => c.id === ctx.activeCompanyId) || companies[0] || null;

    if (companySwitcherLabel) {
        companySwitcherLabel.textContent = activeCompany ? activeCompany.name : (ctx.tenantCode || 'Perusahaan');
    }

    if (!companySwitcherBtn || !companySwitcherPopover || !companySwitcherCombo) {
        return;
    }

    if (companies.length <= 1) {
        companySwitcherBtn.classList.remove('is-interactive');
        if (companySwitcherChevron) {
            companySwitcherChevron.hidden = true;
        }
        closeCompanyPopover();
        return;
    }

    companySwitcherBtn.classList.add('is-interactive');
    if (companySwitcherChevron) {
        companySwitcherChevron.hidden = false;
    }

    const companyComboApi = createSearchableCombobox(companySwitcherCombo, {
        options: companies.map((c) => ({
            value: c.id,
            name: c.name,
            code: c.code || c.companyCode,
            active: c.active !== false
        })),
        inlinePanel: true,
        unitLabel: 'perusahaan',
        searchPlaceholder: 'Ketik nama, kode, atau #ID perusahaan...',
        initialValue: activeCompany?.id ?? null,
        onSelect: async (opt) => {
            if (!opt) {
                return;
            }
            const nextId = Number(opt.value);
            if (uiContext.activeCompanyId === nextId) {
                closeCompanyPopover();
                return;
            }
            uiContext.activeCompanyId = nextId;
            companyComboApi.setValue(nextId);
            if (companySwitcherLabel) {
                companySwitcherLabel.textContent = opt.name || opt.label;
            }
            closeCompanyPopover();
            window.dispatchEvent(new CustomEvent('hris:company-changed', {
                detail: { activeCompanyId: nextId }
            }));
            if (activeMenuItem) {
                await loadMenu(activeMenuItem);
            }
        }
    });

    companySwitcherBtn.addEventListener('click', (e) => {
        e.stopPropagation();
        const willOpen = companySwitcherPopover.hidden;
        companySwitcherPopover.hidden = !willOpen;
        companySwitcherBtn.setAttribute('aria-expanded', String(willOpen));
        if (willOpen) {
            companyComboApi.focusSearch();
        }
    });

    document.addEventListener('click', (e) => {
        if (!companySwitcherPopover.hidden
            && !companySwitcherPopover.contains(e.target)
            && !companySwitcherBtn.contains(e.target)) {
            closeCompanyPopover();
        }
    });
}

// Tutup company popover atau offcanvas drawer dengan tombol Esc bila sedang terbuka.
document.addEventListener('keydown', (e) => {
    if (e.key !== 'Escape') {
        return;
    }
    if (companySwitcherPopover && !companySwitcherPopover.hidden) {
        closeCompanyPopover();
        companySwitcherBtn?.focus();
        return;
    }
    if (sidebarDrawerEl?.classList.contains('is-open')) {
        setSidebarOpen(false);
        sidebarToggleBtn?.focus();
    }
});

/**
 * Merender avatar user pada navbar pojok kanan agar konsisten dengan avatar di halaman Profil Saya:
 * menampilkan foto profil dari RustFS bila tersedia, atau inisial nama lengkap sebagai fallback.
 *
 * @param {boolean} hasPhoto True jika user memiliki foto profil aktif.
 * @param {string} fullName Nama lengkap user untuk atribut alt dan fallback inisial.
 * @param {string|number} [cacheBust=''] Parameter cache-busting agar foto terbaru langsung tampil.
 */
function renderHeaderAvatar(hasPhoto, fullName, cacheBust = '') {
    if (!userAvatarEl) {
        return;
    }
    const initials = getInitials(fullName);
    userAvatarEl.replaceChildren();
    if (hasPhoto) {
        userAvatarEl.classList.add('has-photo');
        const img = document.createElement('img');
        img.className = 'avatar-img';
        img.alt = fullName || 'Foto profil';
        img.src = cacheBust ? `/api/v1/profile/photo?t=${cacheBust}` : '/api/v1/profile/photo';
        img.addEventListener('error', () => {
            userAvatarEl.classList.remove('has-photo');
            userAvatarEl.textContent = initials;
        }, { once: true });
        userAvatarEl.appendChild(img);
    } else {
        userAvatarEl.classList.remove('has-photo');
        userAvatarEl.textContent = initials;
    }
}

function renderHeaderIdentity(ctx) {
    const displayName = ctx.user?.fullName || ctx.user?.username || 'Profil';
    if (userNameEl) {
        userNameEl.textContent = displayName;
    }
    renderHeaderAvatar(Boolean(ctx.user?.hasProfilePhoto), displayName, Date.now());
    if (appTitleEl) {
        appTitleEl.textContent = ctx.appTitle || 'HRIS Back-Office';
    }
    if (appVersionEl) {
        if (ctx.appVersion) {
            const ver = ctx.appVersion.startsWith('v') ? ctx.appVersion : `v${ctx.appVersion}`;
            appVersionEl.textContent = ver;
            appVersionEl.hidden = false;
            if (footerVersionEl) {
                footerVersionEl.textContent = `Versi ${ver}`;
            }
        } else {
            appVersionEl.hidden = true;
        }
    }
}

window.addEventListener('hris:profile-photo-updated', () => {
    if (uiContext?.user) {
        uiContext.user.hasProfilePhoto = true;
    }
    renderHeaderAvatar(true, uiContext?.user?.fullName || uiContext?.user?.username || 'Profil', Date.now());
});

if (profileNavBtn) {
    profileNavBtn.addEventListener('click', () => {
        loadMenu({ id: 'profile', label: 'Profil Saya', icon: 'user' });
    });
}

async function bootstrap() {
    const resp = await apiFetch('/api/v1/ui/context');
    if (!resp.ok) {
        showToast('Gagal memuat konteks sesi HRMS.', 'danger');
        return;
    }
    uiContext = await resp.json();

    renderHeaderIdentity(uiContext);
    setupCompanySwitcher(uiContext);
    renderSidebarMenus('');
    await loadMenu(resolveDashboardItem(uiContext));
}

bootstrap();
