/**
 * Helper UI & HTTP terpusat untuk HRMS:
 * - Otomatis menyertakan CSRF token dari <meta> pada request mutasi.
 * - Redirect ke /login saat menerima HTTP 401.
 */

function readMeta(name) {
    const el = document.querySelector(`meta[name="${name}"]`);
    return el ? el.getAttribute('content') : null;
}

export async function apiFetch(url, options = {}) {
    const headers = new Headers(options.headers || {});
    const method = (options.method || 'GET').toUpperCase();

    if (method !== 'GET' && method !== 'HEAD') {
        const csrfToken = readMeta('_csrf');
        const csrfHeader = readMeta('_csrf_header');
        if (csrfToken && csrfHeader) {
            headers.set(csrfHeader, csrfToken);
        }
    }

    if (options.body && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
        headers.set('Content-Type', 'application/json');
    }

    const response = await fetch(url, {
        ...options,
        headers,
        credentials: 'same-origin'
    });

    if (response.status === 401) {
        window.location.assign('/login');
        throw new Error('Sesi berakhir. Mengalihkan ke halaman login.');
    }

    return response;
}

export function showToast(message, type = 'info') {
    const container = document.getElementById('toast-container');
    if (!container) {
        return;
    }
    const toast = document.createElement('div');
    toast.className = `alert alert-${type}`;
    toast.setAttribute('role', 'status');
    toast.textContent = message;
    container.appendChild(toast);

    if (type !== 'danger') {
        window.setTimeout(() => toast.remove(), 4000);
    }
}
