/**
 * Formatter lintas menu untuk tanggal, angka, masking, inisial, dan badge semantik.
 * Sesuai standar HRIS: kolom uang di grid ditampilkan rata kanan tanpa simbol mata uang
 * (informasi mata uang cukup pada header kolom agar angka tetap rapi & mudah dipindai).
 */

const decimalFormatter = new Intl.NumberFormat('id-ID', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
});

const integerFormatter = new Intl.NumberFormat('id-ID', {
    maximumFractionDigits: 0
});

const SUCCESS_STATUSES = new Set([
    'ACTIVE', 'AKTIF', 'APPROVED', 'PAID', 'CLEAN', 'CLEARED', 'SENT',
    'COMPLETED', 'PUBLISHED', 'YA', 'HADIR', 'PRESENT', 'EARNING'
]);
const WARNING_STATUSES = new Set([
    'BENCH', 'PENDING', 'NEED_REVISION', 'WARN', 'SCHEDULED', 'IN_PROGRESS',
    'QUEUED', 'PROCESSING', 'SP1', 'SP2', 'CALCULATED', 'DEDUCTION', 'LATE'
]);
const DANGER_STATUSES = new Set([
    'TERMINATED', 'REJECTED', 'INFECTED', 'OVERDUE', 'BLOCK', 'BLOCKED',
    'LOCKED', 'FAILED', 'ERROR', 'SP3', 'ABSENT', 'MISSING_OUT'
]);
const NEUTRAL_STATUSES = new Set([
    'RESIGNED', 'EXPIRED', 'CANCELLED', 'DRAFT', 'CLOSED', 'BELUM ADA',
    'NON_AKTIF', 'REVOKED', '-', 'OFF', 'DAY_OFF', 'BELUM AKTIF'
]);

/**
 * Memformat nilai desimal/nominal uang tanpa simbol mata uang (format lokal id-ID).
 *
 * @param {number|string|null|undefined} value Nilai angka mentah.
 * @returns {string} Angka terformat 2 desimal atau '-' jika kosong.
 */
export function formatDecimal(value) {
    if (value === null || value === undefined || value === '') {
        return '-';
    }
    const numeric = Number(value);
    return Number.isFinite(numeric) ? decimalFormatter.format(numeric) : '-';
}

/**
 * Alias formatDecimal untuk konsistensi pemanggilan pada modul payroll & kompensasi.
 *
 * @param {number|string|null|undefined} value Nilai angka mentah.
 * @returns {string} Angka terformat 2 desimal atau '-'.
 */
export function formatNumber(value) {
    return formatDecimal(value);
}

/**
 * Memformat bilangan bulat (jumlah/count) tanpa desimal.
 *
 * @param {number|string|null|undefined} value Nilai integer mentah.
 * @returns {string} Angka bulat terformat atau '-'.
 */
export function formatInteger(value) {
    if (value === null || value === undefined || value === '') {
        return '-';
    }
    const numeric = Number(value);
    return Number.isFinite(numeric) ? integerFormatter.format(Math.trunc(numeric)) : '-';
}

/**
 * Memformat tanggal ISO menjadi format ringkas lokal Indonesia.
 *
 * @param {string|Date|null|undefined} isoDate String tanggal ISO atau objek Date.
 * @returns {string} Tanggal terformat atau '-' jika tidak valid.
 */
export function formatDate(isoDate) {
    if (!isoDate) {
        return '-';
    }
    const parsed = new Date(isoDate);
    return Number.isNaN(parsed.getTime())
        ? '-'
        : parsed.toLocaleDateString('id-ID', { year: 'numeric', month: 'short', day: '2-digit' });
}

/**
 * Memformat timestamp UTC ISO menjadi tanggal & jam ringkas agar mudah dipindai pada audit log.
 *
 * @param {string|null|undefined} isoTimestamp String timestamp ISO-8601.
 * @returns {string} Timestamp ringkas atau '-' jika tidak valid.
 */
export function formatDateTimeUtc(isoTimestamp) {
    if (!isoTimestamp) {
        return '-';
    }
    const parsed = new Date(isoTimestamp);
    if (Number.isNaN(parsed.getTime())) {
        return String(isoTimestamp);
    }
    return `${parsed.toISOString().slice(0, 19).replace('T', ' ')} UTC`;
}

/**
 * Menghapus prefix teknis penyimpanan enkripsi ("ENC:") dari NIK ter-masking
 * agar pengguna hanya melihat pola masking yang bersih di UI.
 *
 * @param {string|null|undefined} value Nilai NIK ter-masking dari API.
 * @returns {string} Nilai masking bersih atau '-'.
 */
export function formatMaskedNik(value) {
    if (value === null || value === undefined || value === '') {
        return '-';
    }
    return String(value).replace(/^ENC:/i, '');
}

/**
 * Mengambil maksimal 2 huruf inisial nama lengkap sebagai fallback avatar ketika foto belum tersedia.
 *
 * @param {string|null|undefined} fullName Nama lengkap karyawan/pengguna.
 * @returns {string} Inisial huruf kapital (atau '?' jika kosong).
 */
export function getInitials(fullName) {
    if (!fullName || typeof fullName !== 'string') {
        return '?';
    }
    const parts = fullName.trim().split(/\s+/).filter(Boolean);
    if (parts.length === 0) {
        return '?';
    }
    if (parts.length === 1) {
        return parts[0].slice(0, 2).toUpperCase();
    }
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

/**
 * Memetakan status domain HRIS ke varian warna badge semantik standar.
 *
 * @param {unknown} status Nilai status dari API.
 * @returns {'success'|'warning'|'danger'|'neutral'|'info'} Nama varian badge.
 */
export function getBadgeVariant(status) {
    const normalized = String(status ?? '').trim().toUpperCase();
    if (SUCCESS_STATUSES.has(normalized)) {
        return 'success';
    }
    if (WARNING_STATUSES.has(normalized)) {
        return 'warning';
    }
    if (DANGER_STATUSES.has(normalized)) {
        return 'danger';
    }
    if (NEUTRAL_STATUSES.has(normalized)) {
        return 'neutral';
    }
    return 'info';
}

/**
 * Menerapkan class warna badge semantik yang tenang dan konsisten di Light & Dark Mode
 * menggunakan token desain app.css tanpa bentrok utility !important Bootstrap.
 *
 * @param {HTMLElement|null} el Elemen badge target.
 * @param {unknown} status Nilai status.
 */
export function applyBadge(el, status) {
    if (!el) {
        return;
    }
    const variant = getBadgeVariant(status);
    el.classList.remove(
        'badge-success', 'badge-warning', 'badge-danger', 'badge-neutral', 'badge-info'
    );
    el.classList.add('badge', `badge-${variant}`);
}

/**
 * Memformat satu sel grid berdasarkan tipe kolom atau hook formatter kustom per menu.
 *
 * @param {unknown} value Nilai sel.
 * @param {{ type?: string }} column Definisi kolom.
 * @param {object} row Data baris penuh.
 * @param {(val: unknown, col: object, row: object) => string|undefined} [customFormatter] Hook formatter khusus menu.
 * @returns {string} Nilai sel terformat.
 */
export function formatCell(value, column, row, customFormatter) {
    if (typeof customFormatter === 'function') {
        const custom = customFormatter(value, column, row);
        if (custom !== undefined) {
            return custom;
        }
    }
    switch (column?.type) {
        case 'money':
        case 'decimal':
            return formatDecimal(value);
        case 'integer':
        case 'count':
            return formatInteger(value);
        case 'date':
            return formatDate(value);
        default:
            return value ?? '-';
    }
}
