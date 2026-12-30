# QA Test Scenarios: `hrms/disciplinary`

- **Modul Acuan**: [`docs/hrms/modules/disciplinary.md`](../modules/disciplinary.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-DSC-P01** | `BR-DSC-01`, `BR-DSC-05` | Terbitkan SP dengan lampiran privat | `HR_ADMIN` menerbitkan `SP1` (`validity_months = 6`) + upload PDF valid. | Status `ACTIVE`, `end_date` terhitung otomatis 6 bulan; file privat di RustFS; tercatat di `audit_log`. |
| **TC-DSC-P02** | `BR-DSC-02` | Kedaluwarsa otomatis (`EXPIRED`) | Jalankan job harian setelah `end_date` lewat. | Status berubah menjadi **`EXPIRED`**; tidak lagi memblokir/memberi `WARN` pada `career`/`mutation`; riwayat tetap tersimpan. |
| **TC-DSC-P03** | `BR-DSC-02` | Pencabutan resmi (`REVOKED`) | `HR_ADMIN` mencabut SP aktif + alasan wajib. | Status menjadi **`REVOKED`**; tidak lagi memicu `WARN`/`BLOCK`; tercatat di `audit_log`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-DSC-N01** | `BR-DSC-01` | `end_date < effective_date` atau tanpa alasan | Kirim payload SP dengan tanggal terbalik atau alasan kosong. | Ditolak `400 Bad Request`. |
| **TC-DSC-N02** | `BR-DSC-02` | `REVOKED` tanpa `revoked_reason` | Kirim alasan kosong/spasi. | Ditolak `400 Bad Request`. |
| **TC-DSC-N03** | §4 (Delete) | Coba `HARD_DELETE` record SP | Request `DELETE` permanen. | Ditolak `409 Conflict` (`IMMUTABLE`). |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-DSC-E01** | `BR-DSC-03` | SP retroaktif saat periode sudah `PAID` | `effective_date` mundur ke bulan `PAID` (non-finansial). | Record SP tersimpan dengan `effective_date` & `issued_date` jelas tanpa mengubah payroll `PAID`. |
| **TC-DSC-E02** | §5 | Job `EXPIRED` multi-instance | 2 instance `hrms` berjalan bersamaan. | ShedLock memastikan update `ACTIVE → EXPIRED` berjalan **1 kali** tanpa duplikasi audit. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-DSC-R01** | `BR-DSC-04`, `C-02` | `CLIENT_SUPERVISOR` (*outsourcing*) akses/terbitkan SP | Supervisor Klien A mencoba `POST` atau `GET` dokumen SP karyawan penempatannya. | Ditolak `403 Forbidden`. |
| **TC-DSC-R02** | §2 | `EMPLOYEE` / `PAYROLL_OFFICER` download dokumen SP | Akses URL *streaming proxy* `sp_doc_id`. | Ditolak `403 Forbidden`. |
| **TC-DSC-R03** | `C-02` | Isolasi lintas `tenant` / `company` | `HR_ADMIN` PT A mengakses SP karyawan PT B. | Ditolak `404`/`403` oleh RBAC & RLS. |
