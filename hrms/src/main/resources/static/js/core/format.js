/**
 * Formatter lintas menu untuk tanggal, angka, masking, inisial, dan badge semantik.
 * Kolom uang di grid ditampilkan rata kanan tanpa simbol mata uang sesuai konvensi HRIS.
 */

const decimalFormatter = new Intl.NumberFormat('id-ID', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
});

const integerFormatter = new Intl.NumberFormat('id-ID', {
    maximumFractionDigits: 0
});

const SUCCESS_STATUSES = new Set([
    'ACTIVE', 'AKTIF', 'APPROVED', 'PAID', 'CLEAN', 'CLEARED', 'SENT', 'COMPLETED', 'PUBLISHED', 'YA'
]);
const WARNING_STATUSES = new Set([
    'BENCH', 'PENDING', 'NEED_REVISION', 'WARN', 'SCHEDULED', 'IN_PROGRESS', 'QUEUED', 'PROCESSING'
]);
const DANGER_STATUSES = new Set([
    'TERMINATED', 'REJECTED', 'INFECTED', 'OVERDUE', 'BLOCK', 'BLOCKED', 'LOCKED', 'FAILED', 'ERROR'
]);
const NEUTRAL_STATUSES = new Set([
    'RESIGNED', 'EXPIRED', 'CANCELLED', 'DRAFT', 'CLOSED', 'BELUM ADA', 'NON_AKTIF', 'REVOKED', '-'
]);

export function formatDecimal(value) {
    if (value === null || value === undefined || value === '') {
        return '-';
    }
    const numeric = Number(value);
    return Number.isFinite(numeric) ? decimalFormatter.format(numeric) : '-';
}

export function formatNumber(value) {
    return formatDecimal(value);
}

export function formatInteger(value) {
    if (value === null || value === undefined || value === '') {
        return '-';
    }
    const numeric = Number(value);
    return Number.isFinite(numeric) ? integerFormatter.format(Math.trunc(numeric)) : '-';
}

export function formatDate(isoDate) {
    if (!isoDate) {
        return '-';
    }
    const parsed = new Date(isoDate);
    return Number.isNaN(parsed.getTime())
        ? '-'
        : parsed.toLocaleDateString('id-ID', { year: 'numeric', month: 'short', day: '2-digit' });
}

export function formatMaskedNik(value) {
    if (value === null || value === undefined || value === '') {
        return '-';
    }
    return String(value).replace(/^ENC:/i, '');
}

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

export function applyBadge(el, status) {
    if (!el) {
        return;
    }
    el.classList.remove('badge-success', 'badge-warning', 'badge-danger', 'badge-neutral', 'badge-info');
    el.classList.add('badge', `badge-${getBadgeVariant(status)}`);
}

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
