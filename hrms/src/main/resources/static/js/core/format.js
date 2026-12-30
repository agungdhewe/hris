/**
 * Formatter lintas menu untuk tanggal, angka, dan status.
 * Kolom uang di grid ditampilkan tanpa simbol mata uang sesuai konvensi HRIS.
 */

const decimalFormatter = new Intl.NumberFormat('id-ID', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
});

export function formatDecimal(value) {
    if (value === null || value === undefined || value === '') {
        return '-';
    }
    const numeric = Number(value);
    return Number.isFinite(numeric) ? decimalFormatter.format(numeric) : '-';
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
