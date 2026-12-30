# QA Test Scenarios: `ess/approval`

- **Modul Acuan**: [`docs/ess/modules/approval.md`](../modules/approval.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAP-P01** | `BR-EAP-01` | Approve pengajuan normal | Buka item `PENDING` → klik `Approve` → konfirmasi di custom dialog. | Status berubah `APPROVED`, toast `top-center`, pindah ke tab *Riwayat Keputusan*. |
| **TC-EAP-P02** | `BR-EAP-01` | `Minta Revisi` & `Reject` dengan alasan | Klik `Minta Revisi` / `Reject` → isi alasan → konfirmasi. | Status menjadi `NEED_REVISION` / `REJECTED`; alasan tampil ke pemohon & tercatat di `audit_log`. |
| **TC-EAP-P03** | `BR-EAP-02` | Approve via Delegasi & Eskalasi `OVERDUE` | Delegasi / penerima eskalasi memutus item bertanda `DELEGASI` / `ESKALASI`. | Berhasil; `audit_log` mencatat `acted_by` + `delegated_from`/`escalated_from`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAP-N01** | `BR-EAP-01` | `Minta Revisi` / `Reject` tanpa alasan | Kosongkan alasan. | Ditolak `400 Bad Request`; dialog tetap terbuka. |
| **TC-EAP-N02** | `BR-EAP-03` | *Self-approval* | Approver mencoba menyetujui pengajuannya sendiri. | Ditolak `403 Forbidden`. |
| **TC-EAP-N03** | `BR-EAP-04` | Approve item di periode `LOCKED` | Klik `Approve` pada item lama saat periode sudah `LOCKED`. | Ditolak `409 Conflict`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAP-E01** | `BR-EAP-03` | Atasan & delegasi klik `Approve` bersamaan | 2 request paralel untuk item yang sama. | Hanya 1 berhasil (`200`); yang lain mendapat `409 Conflict` & list ter-refresh. |
| **TC-EAP-E02** | §1 | Badge visual pada layar `< 768px` | Buka item `BACKDATE` + `OVERDUE` + `ADVANCE_LEAVE`. | Semua badge tampil jelas & target tombol minimal `44×44 px`. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAP-R01** | §2 | Approve item di luar wewenang | Manajer lain memanggil endpoint keputusan `approvalId` milik unit lain. | Ditolak `403 Forbidden`. |
| **TC-EAP-R02** | §2, `C-02` | `CLIENT_SUPERVISOR` melihat data sensitif | Buka detail pengajuan di `ess/approval`. | Hanya tampil konteks operasional; tidak menampilkan gaji/NIK/SP. |
