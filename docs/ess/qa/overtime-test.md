# QA Test Scenarios: `ess/overtime`

- **Modul Acuan**: [`docs/ess/modules/overtime.md`](../modules/overtime.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EOT-P01** | `BR-EOT-01`, `BR-EOT-02` | Ajukan lembur valid di luar jam shift | Shift 08:00–17:00; ajukan lembur 17:30–20:00 + alasan. | Berhasil (`201`), status `PENDING`; setelah `APPROVED` muncul di `overtime_entry` (`source = WORKFLOW`). |
| **TC-EOT-P02** | `BR-EOT-03` | Lembur *backdate* dalam batas | Ajukan lembur H-1 (batas 3 hari kerja). | Berhasil dengan badge `BACKDATE`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EOT-N01** | `BR-EOT-02` | Jam lembur bertabrakan dengan shift reguler | Shift 08:00–17:00; ajukan lembur 15:00–18:00. | Ditolak `400`/`409`. |
| **TC-EOT-N02** | `BR-EOT-03` | Ajukan lembur di periode `LOCKED` | Pilih tanggal di bulan terkunci. | Ditolak `409 Conflict`. |
| **TC-EOT-N03** | `BR-EOT-04` | Mode `WORKFLOW` dimatikan (hanya `UPLOAD`) | Hit API `/ess/overtime`. | Menu tersembunyi & ditolak `403`/`404`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EOT-E01** | §5 | Retry submit saat timeout | Kirim 2× `Idempotency-Key` sama. | Hanya 1 pengajuan lembur yang dibuat. |
| **TC-EOT-E02** | `BR-EOT-02` | Lembur setelah shift lintas hari (`22:00–06:00`) | Ajukan lembur `06:00–08:00` pasca shift malam. | Terikat pada `shift_work_date` shift malam yang sesuai. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EOT-R01** | §2 | Akses lembur karyawan lain (IDOR) | Manipulasi `employmentId` / `overtimeId`. | Ditolak `403 Forbidden`. |
| **TC-EOT-R02** | §2 | Akun alumni *read-only* pasca exit | Coba submit lembur. | Ditolak `403 Forbidden`. |
