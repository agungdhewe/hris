/**
 * Formatter lintas menu untuk tanggal, angka, dan sel grid.
 * Kolom uang di grid ditampilkan rata kanan tanpa simbol mata uang sesuai konvensi HRIS.
 */

const decimalFormatter = new Intl.NumberFormat('id-ID', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
});

const integerFormatter = new Intl.NumberFormat('id-ID', {
    maximumFractionDigits: 0
});

export function formatDecimal(value) {
    if (value === null || value === undefined || value === '') {
        return '-';
    }
    const numeric = Number(value);
    return Number.isFinite(numeric) ? decimalFormatter.format(numeric) : '-';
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
