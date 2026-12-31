/**
 * Pengelola Remember Me & Show/Hide Password di halaman login (CSP-safe ES Module).
 * Hanya menyimpan tenant_code dan username di localStorage (dilarang menyimpan password).
 */

const STORAGE_KEY = 'hris_login_remember';
const SVG_NS = 'http://www.w3.org/2000/svg';

const formEl = document.getElementById('login-form');
const tenantEl = document.getElementById('tenant_code');
const usernameEl = document.getElementById('username');
const passwordEl = document.getElementById('password');
const togglePasswordBtn = document.getElementById('toggle-password');
const rememberEl = document.getElementById('remember-me');

function createEyeIcon(visible) {
    const svg = document.createElementNS(SVG_NS, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('width', '18');
    svg.setAttribute('height', '18');
    svg.setAttribute('fill', 'none');
    svg.setAttribute('stroke', 'currentColor');
    svg.setAttribute('stroke-width', '2');
    svg.setAttribute('stroke-linecap', 'round');
    svg.setAttribute('stroke-linejoin', 'round');
    svg.setAttribute('aria-hidden', 'true');

    if (visible) {
        // Eye-off (klik untuk menyembunyikan password)
        const paths = [
            'M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94',
            'M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19',
            'M14.12 14.12a3 3 0 1 1-4.24-4.24',
            'M1 1l22 22'
        ];
        for (const d of paths) {
            const p = document.createElementNS(SVG_NS, 'path');
            p.setAttribute('d', d);
            svg.appendChild(p);
        }
    } else {
        // Eye (klik untuk menampilkan password)
        const p = document.createElementNS(SVG_NS, 'path');
        p.setAttribute('d', 'M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z');
        svg.appendChild(p);

        const c = document.createElementNS(SVG_NS, 'circle');
        c.setAttribute('cx', '12');
        c.setAttribute('cy', '12');
        c.setAttribute('r', '3');
        svg.appendChild(c);
    }
    return svg;
}

/**
 * Memperbarui ikon mata dan atribut aksesibilitas pada tombol show/hide password.
 *
 * @param {boolean} visible True jika password sedang ditampilkan sebagai plain text.
 */
function updatePasswordToggle(visible) {
    if (!togglePasswordBtn) {
        return;
    }
    const label = visible ? 'Sembunyikan password' : 'Tampilkan password';
    togglePasswordBtn.setAttribute('aria-label', label);
    togglePasswordBtn.setAttribute('title', label);
    togglePasswordBtn.setAttribute('aria-pressed', String(visible));
    togglePasswordBtn.replaceChildren(createEyeIcon(visible));
}

if (togglePasswordBtn && passwordEl) {
    updatePasswordToggle(false);
    togglePasswordBtn.addEventListener('click', () => {
        const nextVisible = passwordEl.type === 'password';
        passwordEl.type = nextVisible ? 'text' : 'password';
        updatePasswordToggle(nextVisible);
        passwordEl.focus();
    });
}

/**
 * Memulihkan tenantCode dan username dari localStorage jika "Ingat saya" sebelumnya dicentang.
 * Password tidak pernah dipulihkan/disimpan di storage browser demi keamanan (andalkan autofill browser).
 */
function restoreRemembered() {
    try {
        const raw = localStorage.getItem(STORAGE_KEY);
        if (!raw) {
            return;
        }
        const saved = JSON.parse(raw);
        let restored = false;

        if (tenantEl && typeof saved.tenantCode === 'string' && saved.tenantCode) {
            tenantEl.value = saved.tenantCode;
            restored = true;
        }
        if (usernameEl && typeof saved.username === 'string' && saved.username) {
            usernameEl.value = saved.username;
            restored = true;
        }

        if (restored && rememberEl) {
            rememberEl.checked = true;
            if (passwordEl) {
                passwordEl.focus();
            }
        }
    } catch {
        // Abaikan jika localStorage tidak tersedia atau korup
    }
}

if (formEl) {
    restoreRemembered();

    formEl.addEventListener('submit', () => {
        try {
            // Simpan hanya tenantCode dan username; dilarang menyimpan password di localStorage/cookie.
            if (rememberEl && rememberEl.checked) {
                const payload = {
                    tenantCode: tenantEl ? tenantEl.value.trim() : '',
                    username: usernameEl ? usernameEl.value.trim() : ''
                };
                localStorage.setItem(STORAGE_KEY, JSON.stringify(payload));
            } else {
                localStorage.removeItem(STORAGE_KEY);
            }
        } catch {
            // Abaikan jika localStorage diblokir
        }
    });
}
