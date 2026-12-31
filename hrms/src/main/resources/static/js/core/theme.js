/**
 * Pengelola tema Light / Dark Mode berbasis CSS Custom Properties ([data-theme="dark"]).
 * Diimplementasikan sebagai ES Module eksternal agar 100% patuh CSP (script-src 'self', tanpa inline script).
 */

const STORAGE_KEY = 'hris_theme';

/**
 * Menentukan tema awal dari preferensi tersimpan di localStorage,
 * dengan fallback prefers-color-scheme OS pada kunjungan pertama.
 *
 * @returns {'light'|'dark'} Tema awal yang dipilih.
 */
function getPreferredTheme() {
    try {
        const saved = localStorage.getItem(STORAGE_KEY);
        if (saved === 'light' || saved === 'dark') {
            return saved;
        }
    } catch {
        // Abaikan jika localStorage diblokir oleh kebijakan privasi browser.
    }
    return window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches
        ? 'dark'
        : 'light';
}

function createThemeIcon(theme) {
    const icon = document.createElement('i');
    icon.className = theme === 'dark' ? 'bi bi-sun-fill' : 'bi bi-moon-stars-fill';
    icon.setAttribute('aria-hidden', 'true');
    return icon;
}

/**
 * Menerapkan tema ke atribut data-theme pada root HTML dan menyimpannya ke localStorage.
 *
 * @param {'light'|'dark'} theme Tema yang akan diterapkan.
 * @returns {'light'|'dark'} Tema final yang aktif.
 */
export function applyTheme(theme) {
    const resolved = theme === 'dark' ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', resolved);
    document.documentElement.setAttribute('data-bs-theme', resolved);
    try {
        localStorage.setItem(STORAGE_KEY, resolved);
    } catch {
        // Abaikan jika storage diblokir.
    }
    updateThemeButtons(resolved);
    return resolved;
}

function updateThemeButtons(theme) {
    const buttons = document.querySelectorAll('[data-action="toggle-theme"]');
    const isDark = theme === 'dark';
    const label = isDark ? 'Aktifkan Mode Terang' : 'Aktifkan Mode Gelap';
    buttons.forEach((btn) => {
        btn.setAttribute('aria-label', label);
        btn.setAttribute('title', label);
        btn.setAttribute('aria-pressed', String(isDark));
        btn.replaceChildren(createThemeIcon(theme));
    });
}

/**
 * Mengubah tema aktif antara Light Mode dan Dark Mode.
 *
 * @returns {'light'|'dark'} Tema baru setelah toggle.
 */
export function toggleTheme() {
    const current = document.documentElement.getAttribute('data-theme') === 'dark' ? 'dark' : 'light';
    return applyTheme(current === 'dark' ? 'light' : 'dark');
}

/**
 * Menginisialisasi tema halaman dan mengikat seluruh tombol [data-action="toggle-theme"]
 * (aman dipanggil ulang setelah konten dinamis dimuat).
 */
export function initTheme() {
    const initial = getPreferredTheme();
    document.documentElement.setAttribute('data-theme', initial);
    document.documentElement.setAttribute('data-bs-theme', initial);
    updateThemeButtons(initial);

    document.querySelectorAll('[data-action="toggle-theme"]').forEach((btn) => {
        // Cegah listener ganda saat initTheme dipanggil ulang pada halaman profil.
        if (btn.dataset.themeBound === 'true') {
            return;
        }
        btn.dataset.themeBound = 'true';
        btn.addEventListener('click', () => {
            toggleTheme();
        });
    });
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initTheme);
} else {
    initTheme();
}
