# QA Test Scenarios: `hrms/career`

- **Modul Acuan**: [`docs/hrms/modules/career.md`](../modules/career.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-CR-P01** | `BR-CR-01` | Catat promosi & perpanjangan PKWT | Buat event `PROMOTION` dengan `effective_date = hari ini` + lampiran SK PDF valid. | Tersimpan & berstatus `APPLIED`; riwayat tampil kronologis; masuk `audit_log`. |
| **TC-CR-P02** | `BR-CR-01` | Event *scheduled* masa depan | Buat event `STATUS_CHANGE` efektif bulan depan. | Status `SCHEDULED`; tidak memengaruhi data aktif sebelum `effective_date`. |
| **TC-CR-P03** | `BR-CR-02` | Promosi dengan SP aktif mode `WARN` | Karyawan punya SP1 aktif (`promotion_effect = WARN`) → isi alasan wajib & submit. | Berhasil (atau `PENDING_APPROVAL` bila *toggle* approval khusus aktif); tercatat `sp_override_reason` di `audit_log`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-CR-N01** | `BR-CR-01` | `effective_date < join_date` | Simpan promosi dengan tanggal efektif sebelum tanggal bergabung. | Ditolak `400 Bad Request`. |
| **TC-CR-N02** | `BR-CR-02` | Promosi diblokir SP aktif (`BLOCK`) | Karyawan punya SP2 aktif (`promotion_effect = BLOCK`). | Ditolak `409 Conflict`. |
| **TC-CR-N03** | `BR-CR-02` | Override `WARN` tanpa alasan | Kosongkan `sp_override_reason`. | Ditolak `400 Bad Request`. |
| **TC-CR-N04** | §4 (Delete) | Coba `HARD_DELETE` riwayat `APPLIED` | Kirim `DELETE` pada event `APPLIED`. | Ditolak `409 Conflict` (`IMMUTABLE`). |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-CR-E01** | `BR-CR-04` | Dua event pada `effective_date` yang sama | Buat `STATUS_CHANGE` dan `PROMOTION` pada tanggal sama. | Keduanya tersimpan berurutan deterministik via `sequence_no`. |
| **TC-CR-E02** | `BR-CR-03` | Promosi retroaktif pada periode `PAID` | `effective_date` berada di bulan yang sudah `PAID`. | Histori karier tercatat tanpa mengubah angka payroll `PAID` (dampak finansial via `payroll_adjustment` `P-17`). |
| **TC-CR-E03** | §5 | Job penerapan `SCHEDULED` pada multi-instance | 2 instance `hrms` berjalan saat `effective_date` tiba. | ShedLock memastikan event hanya diterapkan **1 kali**. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-CR-R01** | §2 | `CLIENT_SUPERVISOR` / `EMPLOYEE` akses SK karier | Coba download dokumen SK lewat *streaming proxy*. | Ditolak `403 Forbidden`. |
| **TC-CR-R02** | `C-02` | Isolasi lintas `tenant` / `company` | `HR_ADMIN` PT A mengakses riwayat karyawan PT B. | Ditolak `404`/`403` oleh RBAC & RLS. |
| **TC-CR-R03** | `BR-MP-05` | Modul `career` nonaktif (*Payroll Only*) | Hit API `/career`. | Ditolak `403`/`404`. |
