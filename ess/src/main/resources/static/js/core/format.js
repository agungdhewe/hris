/**
 * Formatter lintas menu ESS untuk tanggal dan angka.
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
