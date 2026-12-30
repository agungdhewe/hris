/**
 * Pengelola tema Light / Dark Mode berbasis CSS Custom Properties ([data-theme="dark"]).
 * CSP-safe (ES Module eksternal, tanpa inline script).
 */

const STORAGE_KEY = 'hris_theme';
const SVG_NS = 'http://www.w3.org/2000/svg';

function getPreferredTheme() {
    try {
        const saved = localStorage.getItem(STORAGE_KEY);
        if (saved === 'light' || saved === 'dark') {
            return saved;
        }
    } catch {
        // Abaikan jika storage diblokir
    }
    return window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches
        ? 'dark'
        : 'light';
}

function createThemeIcon(theme) {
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

    if (theme === 'dark') {
        // Ikon matahari (klik untuk beralih ke Light Mode)
        const circle = document.createElementNS(SVG_NS, 'circle');
        circle.setAttribute('cx', '12');
        circle.setAttribute('cy', '12');
        circle.setAttribute('r', '4');
        svg.appendChild(circle);

        const rays = [
            ['12', '2', '12', '4'],
            ['12', '20', '12', '22'],
            ['4.93', '4.93', '6.34', '6.34'],
            ['17.66', '17.66', '19.07', '19.07'],
            ['2', '12', '4', '12'],
            ['20', '12', '22', '12'],
            ['6.34', '17.66', '4.93', '19.07'],
            ['19.07', '4.93', '17.66', '6.34']
        ];
        for (const [x1, y1, x2, y2] of rays) {
            const line = document.createElementNS(SVG_NS, 'line');
            line.setAttribute('x1', x1);
            line.setAttribute('y1', y1);
            line.setAttribute('x2', x2);
            line.setAttribute('y2', y2);
            svg.appendChild(line);
        }
    } else {
        // Ikon bulan (klik untuk beralih ke Dark Mode)
        const path = document.createElementNS(SVG_NS, 'path');
        path.setAttribute('d', 'M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z');
        svg.appendChild(path);
    }
    return svg;
}

export function applyTheme(theme) {
    const resolved = theme === 'dark' ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', resolved);
    try {
        localStorage.setItem(STORAGE_KEY, resolved);
    } catch {
        // Abaikan jika storage diblokir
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

export function toggleTheme() {
    const current = document.documentElement.getAttribute('data-theme') === 'dark' ? 'dark' : 'light';
    return applyTheme(current === 'dark' ? 'light' : 'dark');
}

export function initTheme() {
    const initial = getPreferredTheme();
    document.documentElement.setAttribute('data-theme', initial);
    updateThemeButtons(initial);

    document.querySelectorAll('[data-action="toggle-theme"]').forEach((btn) => {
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
