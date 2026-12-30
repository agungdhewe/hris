# QA Test Scenarios: `hrms/compensation-benefit`

- **Modul Acuan**: [`docs/hrms/modules/compensation-benefit.md`](../modules/compensation-benefit.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-CB-P01** | `BR-CB-01` | Tambah master komponen dinamis | Buat komponen `VARIABLE_EARNING` (Tunjangan Makan, `is_taxable = true`, `is_bpjs_basis = false`). | Tersimpan (`201`) dan tersedia untuk penetapan & payroll tanpa ubah kode. |
| **TC-CB-P02** | `BR-CB-03` | Perubahan gaji tengah periode | Buat `compensation_assignment` baru efektif tgl 16 bulan berjalan (`OPEN`). | Record lama tidak tertimpa; kedua segmen siap dihitung prorata oleh payroll (`P-14`). |
| **TC-CB-P03** | `BR-CB-07` | Import variabel CSV/XLSX (*Payroll Only*) | Upload file rekap bonus/tunjangan 500 karyawan. | Staging preview 0 error; commit atomik menyimpan seluruh 500 baris. |
| **TC-CB-P04** | `BR-CB-05` | Kenaikan gaji dengan SP aktif mode `WARN` | Karyawan punya SP1 aktif (`salary_effect = WARN`) → isi alasan wajib. | Tersimpan dengan `sp_override_reason` tercatat di `audit_log`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-CB-N01** | `BR-CB-02` | Nominal negatif / format desimal salah | Kirim `amount = -500000`. | Ditolak `400 Bad Request`. |
| **TC-CB-N02** | `BR-CB-04` | Perubahan gaji retroaktif ke periode `PAID` | `effective_date` mundur ke bulan `PAID`. | Ditolak `409 Conflict` (`P-08`). |
| **TC-CB-N03** | `BR-CB-05` | Kenaikan gaji diblokir SP aktif (`BLOCK`) | Karyawan punya SP2 (`salary_effect = BLOCK`). | Ditolak `409 Conflict`. |
| **TC-CB-N04** | §4 (Delete) | Coba `HARD_DELETE` komponen yang sudah terpakai | Hapus permanen Gaji Pokok yang sudah masuk payroll. | Ditolak `409 Conflict`; arahkan ke **`NON_AKTIF`**. |
| **TC-CB-N05** | `BR-CB-07` | Import variabel mengandung baris error | Upload CSV dengan 49 baris valid + 1 baris nominal negatif. | Commit diblokir (**atomic rollback**); preview menampilkan detail baris gagal. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-CB-E01** | `BR-CB-07` | Double-submit import dengan file/`Idempotency-Key` sama | Ulangi commit import saat timeout. | Tidak menghasilkan duplikasi baris nilai variabel. |
| **TC-CB-E02** | `BR-CB-02` | Nominal besar & skala `BigDecimal` | Simpan tunjangan/gaji dengan presisi 4 desimal. | Tidak ada error pembulatan *floating point*. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-CB-R01** | §2, `C-02` | `CLIENT_SUPERVISOR` / `EMPLOYEE` akses nominal gaji | Hit endpoint `/compensation`. | Ditolak `403 Forbidden`. |
| **TC-CB-R02** | `C-02` | Isolasi lintas `tenant` / `company` | `PAYROLL_OFFICER` PT A akses gaji karyawan PT B. | Ditolak `404`/`403` oleh RBAC & RLS. |
| **TC-CB-R03** | §2.2 GEMINI | Grid nominal uang | Buka grid `compensation_assignment`. | Kolom nominal **rata kanan, tanpa simbol mata uang** di sel; `searchable combobox` dipakai untuk `Employee` & `PayrollComponent`. |
