import { apiFetch, showToast } from './ui.js';

const SVG_NS = 'http://www.w3.org/2000/svg';

const MENU_GROUPS = [
    {
        title: 'Karyawan & Siklus Hidup',
        items: [
            { id: 'employee', label: 'Manajemen Karyawan', module: 'employee', icon: 'users' },
            { id: 'onboarding', label: 'Onboarding Karyawan', module: 'onboarding', icon: 'user-plus' },
            { id: 'career', label: 'Karier & Promosi', module: 'career', icon: 'trending-up' },
            { id: 'mutation', label: 'Mutasi & Penempatan', module: 'mutation', icon: 'repeat' },
            { id: 'disciplinary', label: 'Surat Peringatan (SP)', module: 'disciplinary', icon: 'alert-triangle' },
            { id: 'exitClearance', label: 'Exit & Clearance', module: 'exit-clearance', icon: 'log-out' }
        ]
    },
    {
        title: 'Waktu & Kehadiran',
        items: [
            { id: 'shift', label: 'Shift & Jadwal Kerja', module: 'shift', icon: 'clock' },
            { id: 'attendance', label: 'Absensi & Lembur', module: 'attendance', icon: 'calendar-check' },
            { id: 'leave', label: 'Cuti & Approval', module: 'leave', icon: 'calendar' }
        ]
    },
    {
        title: 'Kompensasi & Payroll',
        items: [
            { id: 'compensation', label: 'Kompensasi & Benefit', module: 'compensation-benefit', icon: 'wallet' },
            { id: 'payroll', label: 'Penggajian & Pajak PPh 21', module: 'payroll', icon: 'banknote' }
        ]
    },
    {
        title: 'Master & Sistem',
        items: [
            { id: 'masterOrg', label: 'Master Organisasi & Lokasi', module: 'master-policy', icon: 'building' },
            { id: 'masterPolicy', label: 'Kalender, Pay Group & Kebijakan', module: 'master-policy', icon: 'sliders' },
            { id: 'userInvitations', label: 'Undangan Pengguna', module: 'master-policy', icon: 'mail' },
            { id: 'auditLog', label: 'Audit Log & Versioning', module: 'audit-versioning', icon: 'shield' }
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
    'sliders': ['M4 21v-7', 'M4 10V3', 'M12 21v-9', 'M12 8V3', 'M20 21v-5', 'M20 12V3', 'M1 14h6', 'M9 8h6', 'M17 16h6'],
    'mail': ['M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2z', 'M22 6l-10 7L2 6'],
    'shield': ['M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z']
};

const sidebarEl = document.getElementById('sidebar-nav');
const sidebarDrawerEl = document.getElementById('app-sidebar');
const sidebarBackdropEl = document.getElementById('sidebar-backdrop');
const sidebarToggleBtn = document.getElementById('sidebar-toggle-btn');
const contentEl = document.getElementById('app-content');
const pageTitleEl = document.getElementById('navbar-page-title');
const contextBadgesEl = document.getElementById('navbar-context-badges');
const userChipEl = document.getElementById('navbar-user-chip');
const userRoleEl = document.getElementById('navbar-user-role');
const companyPickerWrap = document.getElementById('company-picker-wrap');
const sitePickerWrap = document.getElementById('site-picker-wrap');

let uiContext = null;
let activeMenuId = null;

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
        const isOpen = sidebarDrawerEl.classList.contains('is-open');
        setSidebarOpen(!isOpen);
    });
}

if (sidebarBackdropEl) {
    sidebarBackdropEl.addEventListener('click', () => setSidebarOpen(false));
}

function setActiveSidebarItem(menuId, label) {
    activeMenuId = menuId;
    if (pageTitleEl) {
        pageTitleEl.textContent = label || 'Beranda';
    }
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

async function loadMenu(item) {
    setActiveSidebarItem(item.id, item.label);
    setSidebarOpen(false);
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
            await mod[mountFnName](contentEl, doc, uiContext);
        }
    } catch (err) {
        showToast('Terjadi kesalahan saat membuka menu.', 'danger');
    }
}

function renderNavbarContext(ctx) {
    if (contextBadgesEl) {
        contextBadgesEl.replaceChildren();
        if (ctx.tenantCode) {
            const tenantBadge = document.createElement('span');
            tenantBadge.className = 'badge badge-neutral';
            tenantBadge.textContent = ctx.tenantCode;
            contextBadgesEl.appendChild(tenantBadge);
        }
        if (ctx.companyCount > 1) {
            const compBadge = document.createElement('span');
            compBadge.className = 'badge badge-info';
            compBadge.textContent = `${ctx.companyCount} Perusahaan`;
            contextBadgesEl.appendChild(compBadge);
        }
    }

    if (userChipEl && userRoleEl && Array.isArray(ctx.roles) && ctx.roles.length > 0) {
        userRoleEl.textContent = ctx.roles[0];
        userChipEl.hidden = false;
    }
}

async function bootstrap() {
    const resp = await apiFetch('/api/v1/ui/context');
    if (!resp.ok) {
        return;
    }
    uiContext = await resp.json();

    if (companyPickerWrap) {
        companyPickerWrap.hidden = !uiContext.showCompanyPicker;
    }
    if (sitePickerWrap) {
        sitePickerWrap.hidden = !uiContext.showSitePicker;
    }

    renderNavbarContext(uiContext);

    sidebarEl.replaceChildren();
    for (const group of MENU_GROUPS) {
        const visibleItems = group.items.filter(
            (item) => uiContext.enabledModules?.[item.module] !== false
        );
        if (visibleItems.length === 0) {
            continue;
        }

        const section = document.createElement('div');
        section.className = 'sidebar-group';

        const heading = document.createElement('div');
        heading.className = 'sidebar-group-title';
        heading.textContent = group.title;
        section.appendChild(heading);

        for (const item of visibleItems) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'sidebar-link';
            btn.dataset.menuId = item.id;
            if (item.id === activeMenuId) {
                btn.classList.add('is-active');
            }

            const icon = createNavIcon(item.icon);
            const label = document.createElement('span');
            label.className = 'sidebar-link-label';
            label.textContent = item.label;

            btn.append(icon, label);
            btn.addEventListener('click', () => loadMenu(item));
            section.appendChild(btn);
        }

        sidebarEl.appendChild(section);
    }
}

bootstrap();
