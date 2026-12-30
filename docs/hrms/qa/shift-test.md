# QA Test Scenarios: `hrms/shift`

- **Modul Acuan**: [`docs/hrms/modules/shift.md`](../modules/shift.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-SHF-P01** | `BR-SHF-01` | Buat shift reguler & shift lintas hari | Buat Shift Pagi (`08:00`–`17:00`) dan Shift Malam (`22:00`–`06:00`). | Shift Malam otomatis berstatus **`is_cross_day = true`**; tersimpan di `audit_log`. |
| **TC-SHF-P02** | `BR-SHF-03` | Pewarisan toleransi & mode istirahat | Buat shift tanpa mengisi override toleransi; lalu buat shift kedua dengan `grace_mode = EXCESS_ONLY` & `break_mode = DEDUCT_EXCESS`. | Shift 1 mewarisi setting `company`/`tenant`; Shift 2 memakai nilai override-nya. |
| **TC-SHF-P03** | `BR-SHF-02` | Jadwal pada 2 `site` beda zona waktu | Assign Shift Pagi (`08:00`–`17:00`) ke karyawan Jakarta (`WIB`) dan Jayapura (`WIT`). | Batas UTC masing-masing berbeda tepat 2 jam sesuai `site.timezone`. |
| **TC-SHF-P04** | `BR-SHF-08` | Import jadwal CSV/XLSX valid | Upload file jadwal valid untuk 500 karyawan (periode `OPEN`). | Staging preview menampilkan 0 error; commit atomik menyimpan seluruh 500 baris. |
| **TC-SHF-P05** | `BR-SHF-05` | `shift_assignment` berbasis `shift_pattern` | Terapkan pola 5 hari kerja + 2 libur untuk 1 bulan. | `shift_assignment` & `is_day_off = true` terbentuk akurat. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-SHF-N01** | `BR-SHF-04` | Durasi kerja bersih <= 0 atau istirahat di luar shift | Buat shift 4 jam dengan `break_minutes = 240`. | Ditolak `400 Bad Request`. |
| **TC-SHF-N02** | `BR-SHF-05` | Overlap shift lintas hari `H-1` dengan shift `H` | `H-1`: Shift Malam (`22:00`–`06:00`); `H`: Shift Subuh (`05:00`–`13:00`). | Ditolak `409 Conflict` karena irisan jam `05:00`–`06:00`. |
| **TC-SHF-N03** | `BR-SHF-06` | Ubah/hapus `shift_assignment` di periode `LOCKED` | Edit jadwal pada tanggal periode `LOCKED`. | Ditolak `409 Conflict`. |
| **TC-SHF-N04** | §4 (Delete) | `HARD_DELETE` master `shift` yang sudah terpakai | Hapus permanen Shift Pagi yang memiliki `attendance_log`. | Ditolak `409 Conflict`; arahkan ke **`NON_AKTIF`**. |
| **TC-SHF-N05** | `BR-SHF-08` | Import jadwal dengan 1 baris error | Upload CSV berisi 49 baris valid + 1 baris `employee_code` tidak dikenal. | Commit diblokir (atomic); staging preview menampilkan baris error beserta penyebabnya. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-SHF-E01** | `BR-SHF-01` | Shift lintas hari di akhir bulan / tahun / hari libur | Assign Shift Malam `31 Des 22:00` – `1 Jan 06:00`. | `shift_work_date` tetap **`31 Des`**; status libur mengacu **`BY_SHIFT_WORK_DATE`** (`H-03`). |
| **TC-SHF-E02** | `BR-SHF-05` | Dua request paralel assign shift overlap | Dua admin menyimpan `shift_assignment` beririsan pada `employment_id` sama secara bersamaan. | Lock per `employment_id` memastikan hanya 1 yang sukses; lainnya mendapat `409 Conflict`. |
| **TC-SHF-E03** | §5 | Retry import dengan `Idempotency-Key` sama | Double-submit commit import. | Tidak menghasilkan duplikasi jadwal. |
| **TC-SHF-E04** | `BR-SHF-04` | Shift *irregular* tanpa jam baku tetap | Karyawan diberi shift dengan `is_irregular = true`. | `ess` menampilkan konteks *irregular* & kontrol ganti arah `IN`/`OUT` eksplisit (`P-20`). |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-SHF-R01** | §2, `C-02` | `CLIENT_SUPERVISOR` ubah master shift global | Request `PUT /shifts/{id}` oleh `CLIENT_SUPERVISOR`. | Ditolak `403 Forbidden`; tetap boleh kelola `shift_assignment` di `work_company_id`/`site_id` miliknya. |
| **TC-SHF-R02** | §2, `C-02` | `CLIENT_SUPERVISOR` ubah jadwal klien lain | Request assign shift karyawan Klien B oleh Supervisor Klien A. | Ditolak `403 Forbidden`. |
| **TC-SHF-R03** | §2 | `EMPLOYEE` / `PAYROLL_OFFICER` ubah jadwal | Kirim `POST`/`PUT` `shift_assignment`. | Ditolak `403 Forbidden` (hanya baca). |
| **TC-SHF-R04** | `BR-MP-05` | Modul `shift` nonaktif (*Payroll Only*) | Hit API `/shifts` saat `module_toggle` off. | Ditolak `403`/`404`. |
