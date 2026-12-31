/**
 * Modul administrasi Hak Akses Role & Menu dinamis (khusus SYSTEM_ADMIN).
 * Menjaga guardrail anti-lockout: izin canRead & canUpdate pada roleAccess untuk SYSTEM_ADMIN
 * selalu terkunci aktif agar admin sistem tidak mengunci dirinya sendiri.
 */

import { apiFetch, clearButtonBusy, setButtonBusy, showToast } from '../core/ui.js';
import { renderGridState } from '../core/template.js';

const ACTIONS = [
    { key: 'canRead', label: 'Baca' },
    { key: 'canCreate', label: 'Tambah' },
    { key: 'canUpdate', label: 'Ubah' },
    { key: 'canDelete', label: 'Hapus' },
    { key: 'canApprove', label: 'Approve' }
];

/**
 * Memuat matriks permission role vs menu dari /api/v1/admin/role-permissions.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen template HTML menu roleAccess.
 */
export async function mountRoleAccess(containerEl, tplDoc) {
    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const tabsEl = containerEl.querySelector('[data-slot="role-tabs"]');
    const tbody = containerEl.querySelector('[data-slot="rows"]');
    const saveBtn = containerEl.querySelector('[data-action="save-matrix"]');

    let matrix = null;
    let selectedRole = 'SYSTEM_ADMIN';
    const permMap = new Map();

    function keyOf(roleCode, menuCode) {
        return `${roleCode}::${menuCode}`;
    }

    function renderRoleTabs() {
        tabsEl.replaceChildren();
        for (const role of matrix.roles) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.role = 'tab';
            btn.className = `btn btn-sm ${role === selectedRole ? 'btn-primary' : 'btn-outline'}`;
            btn.setAttribute('aria-selected', String(role === selectedRole));
            btn.textContent = role;
            btn.addEventListener('click', () => {
                selectedRole = role;
                renderRoleTabs();
                renderMatrixRows();
            });
            tabsEl.appendChild(btn);
        }
    }

    function renderMatrixRows() {
        tbody.replaceChildren();
        let lastGroup = null;

        for (const menu of matrix.menus) {
            if (menu.menuGroup !== lastGroup) {
                lastGroup = menu.menuGroup;
                const grpTr = document.createElement('tr');
                grpTr.className = 'matrix-group-row';
                const grpTd = document.createElement('td');
                grpTd.colSpan = 6;
                grpTd.textContent = menu.menuGroup;
                grpTr.appendChild(grpTd);
                tbody.appendChild(grpTr);
            }

            const k = keyOf(selectedRole, menu.menuCode);
            const rowPerm = permMap.get(k) || {
                roleCode: selectedRole,
                menuCode: menu.menuCode,
                canRead: false,
                canCreate: false,
                canUpdate: false,
                canDelete: false,
                canApprove: false
            };
            permMap.set(k, rowPerm);

            const tr = document.createElement('tr');
            const nameTd = document.createElement('td');
            const cellWrap = document.createElement('div');
            cellWrap.className = 'cell-composite';
            const titleSpan = document.createElement('span');
            titleSpan.textContent = menu.label;
            const codeSpan = document.createElement('span');
            codeSpan.className = 'cell-code';
            codeSpan.textContent = menu.menuCode;
            cellWrap.append(titleSpan, codeSpan);
            nameTd.appendChild(cellWrap);
            tr.appendChild(nameTd);

            for (const act of ACTIONS) {
                const td = document.createElement('td');
                td.className = 'cell-center';

                const cb = document.createElement('input');
                cb.type = 'checkbox';
                cb.className = 'matrix-checkbox';
                cb.checked = Boolean(rowPerm[act.key]);
                cb.setAttribute('aria-label', `${act.label} ${menu.label} untuk ${selectedRole}`);

                // Anti-lockout: SYSTEM_ADMIN wajib selalu memiliki canRead & canUpdate pada roleAccess.
                const isLockoutGuard = selectedRole === 'SYSTEM_ADMIN'
                    && menu.menuCode === 'roleAccess'
                    && (act.key === 'canRead' || act.key === 'canUpdate');
                if (isLockoutGuard) {
                    cb.checked = true;
                    cb.disabled = true;
                    rowPerm[act.key] = true;
                } else {
                    cb.addEventListener('change', () => {
                        rowPerm[act.key] = cb.checked;
                    });
                }

                td.appendChild(cb);
                tr.appendChild(td);
            }

            tbody.appendChild(tr);
        }
    }

    async function loadMatrix() {
        renderGridState(tbody, { colSpan: 6, title: 'Memuat matriks hak akses menu...' });
        const resp = await apiFetch('/api/v1/admin/role-permissions');
        if (!resp.ok) {
            renderGridState(tbody, {
                colSpan: 6,
                title: 'Gagal memuat matriks hak akses',
                actionLabel: 'Coba Lagi',
                onAction: loadMatrix
            });
            showToast('Gagal memuat matriks hak akses menu.', 'danger');
            return;
        }
        matrix = await resp.json();
        permMap.clear();
        for (const p of matrix.permissions || []) {
            permMap.set(keyOf(p.roleCode, p.menuCode), { ...p });
        }
        if (matrix.roles?.length > 0 && !matrix.roles.includes(selectedRole)) {
            selectedRole = matrix.roles[0];
        }
        renderRoleTabs();
        renderMatrixRows();
    }

    saveBtn.addEventListener('click', async () => {
        setButtonBusy(saveBtn, 'Menyimpan...');
        try {
            const payload = { permissions: Array.from(permMap.values()) };
            const resp = await apiFetch('/api/v1/admin/role-permissions', {
                method: 'PUT',
                idempotencyKey: crypto.randomUUID(),
                body: JSON.stringify(payload)
            });
            if (!resp.ok) {
                const err = await resp.json().catch(() => ({}));
                showToast(err.message || 'Gagal menyimpan hak akses.', 'danger');
                return;
            }
            matrix = await resp.json();
            permMap.clear();
            for (const p of matrix.permissions || []) {
                permMap.set(keyOf(p.roleCode, p.menuCode), { ...p });
            }
            renderMatrixRows();
            showToast('Hak akses menu berhasil disimpan.', 'success');
        } finally {
            clearButtonBusy(saveBtn);
        }
    });

    await loadMatrix();
}
