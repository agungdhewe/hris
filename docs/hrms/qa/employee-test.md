# QA Test Scenarios: `hrms/employee`

- **Modul Acuan**: [`docs/hrms/modules/employee.md`](../modules/employee.md)
- **Status**: Draft (Siap Review)
- **Prioritas Cakupan v1**: 1 Perusahaan + uji *Payroll Only*, *Rehire*, isolasi *outsourcing*, RustFS & enkripsi PII

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EMP-P01** | `BR-EMP-01`, `BR-EMP-02` | Tambah karyawan lengkap (3 lapis) | Buat `person` → `employment` → `assignment` utama (dengan `site_id`). | Tersimpan sukses (`201`); `employee_code` & `blind_index` NIK terbentuk; masuk `audit_log`. |
| **TC-EMP-P02** | `BR-EMP-03` | Tambah karyawan mode *Payroll Only* | Aktifkan *Payroll Only*, simpan `person` + `employment` + `pay_group` + rekening tanpa `unit`/`position`/`shift`. | Berhasil (`201`); tidak error `NOT NULL` pada kolom `assignment` opsional. |
| **TC-EMP-P03** | `BR-EMP-04` | Rekening bank berbeda di 2 `employment` (*Group*) | 1 `person` memiliki `employment` di PT A (Bank X) dan PT B (Bank Y). | Keduanya tersimpan independen; perubahan rekening PT A tidak mengubah PT B. |
| **TC-EMP-P04** | `BR-EMP-05` | `user_account` non-karyawan (Konsultan / Auditor / Supervisor Klien) | Buat `user_account` + `role_assignment` tanpa membuat `employment`. | User dapat login sesuai role & scope-nya tanpa muncul di daftar payroll. |
| **TC-EMP-P05** | `BR-EMP-06` | *Rehire* mantan karyawan | Input NIK eks-karyawan yang sudah non-aktif → pilih alur *Rehire*. | `person` lama di-*reuse*, **`employment` baru** dibuat, `user_account` aktif lagi; slip gaji lama & baru tetap terisolasi per `employment`. |
| **TC-EMP-P06** | `BR-EMP-08` | Upload & download dokumen KTP/foto valid (RustFS) | Upload `ktp.pdf` (1 MB) & `foto.jpg` (500 KB), lalu download lewat proxy. | Object key UUID acak + prefix `tenant_id`; download sukses melalui backend proxy dengan header `nosniff` & `CSP: default-src 'none'; sandbox`. |
| **TC-EMP-P07** | `BR-EMP-09` | *Unmask* PII & *bulk export* CSV/Excel | `HR_ADMIN` klik ikon *unmask* NIK dan export daftar karyawan. | NIK tampil sementara; kedua aksi tercatat lengkap di `audit_log` (beserta `tenant_id`, `company_id`, `actor_id`). |
| **TC-EMP-P08** | `BR-EMP-07` | Status `BENCH` pada *outsourcing* | Akhiri `assignment` klien sementara kontrak `employment` masih aktif. | Status karyawan berubah menjadi **`BENCH`**; `work_company_id` kosong; gaji pokok tetap memenuhi syarat payroll. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EMP-N01** | `BR-EMP-02` | NIK duplikat dalam 1 `tenant` | Tambah `person` baru dengan NIK sama (dengan/tanpa spasi atau strip). | Ditolak `409 Conflict` via `blind_index` ternormalisasi; tawarkan alur *Rehire* bila status eks-karyawan. |
| **TC-EMP-N02** | `BR-EMP-08` | Upload file *spoofed extension* (`.exe` di-rename `.pdf`) atau > batas | Upload file berbahaya bernama `ktp.pdf` atau foto `5 MB`. | Ditolak `400 Bad Request` oleh validasi *magic bytes*/MIME aktual & batas ukuran. |
| **TC-EMP-N03** | `BR-EMP-08` | Download file belum `CLEAN` (ClamAV aktif) | Upload file berstatus `PENDING_SCAN` / `INFECTED`, lalu request download. | Download diblokir (`403`/`409`) sampai scan berstatus `CLEAN`. |
| **TC-EMP-N04** | `BR-EMP-10` | `end_date < join_date` atau 2 `assignment` utama overlap | Simpan tanggal akhir sebelum tanggal masuk, atau buat 2 `assignment` utama bertabrakan. | Ditolak `400`/`409`. |
| **TC-EMP-N05** | §4 (Delete) | Coba `HARD_DELETE` karyawan aktif/punya histori payroll | Kirim request `DELETE` permanen pada `employment`. | Ditolak `409 Conflict`; hanya boleh `NON_AKTIF` / terminasi resmi. |
| **TC-EMP-N06** | §5 | Ubah `ptkp_status` / `bank_account` berlaku mundur ke periode `PAID` | Edit data efektif mundur ke bulan `PAID`. | Ditolak `409 Conflict` (`P-08`). |

---

## 3. Skenario Edge Case, Enkripsi & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EMP-E01** | `BR-EMP-02`, `C-03` | NIK identik pada **2 `tenant` berbeda** | Simpan NIK sama di Tenant A dan Tenant B (`FIELD_ENCRYPTION_ENABLED=true`). | Di DB, kolom `_blind_index` Tenant A dan Tenant B **berbeda** (karena mengikat `tenant_id`), sehingga tidak bocor korelasi lintas tenant. |
| **TC-EMP-E02** | `BR-EMP-09`, `C-03` | Rotasi kunci enkripsi & *blind index* (`v1 → v2`) | Aktifkan `V2` (pertahankan `V1` + *dual-lookup*), simpan karyawan baru, cek duplikat dengan karyawan `v1`. | Karyawan lama `v1` & baru `v2` sama-sama terbaca; cek duplikat NIK lintas versi tetap akurat. |
| **TC-EMP-E03** | `BR-EMP-05`, `C-01` | Terminasi mendadak (*instant revocation* lintas namespace Redis) | Saat karyawan sedang login di `ess`, HR Admin memutus akses dari `hrms`. | Seluruh session di `user_sessions:{tenantId}:{userId}` (termasuk namespace `ess`) langsung terhapus; request `ess` berikutnya mendapat `401`. |
| **TC-EMP-E04** | `BR-EMP-05`, `P-12` | Karyawan keluar dari PT A tapi masih aktif di PT B (*Group*) | Non-aktifkan `employment` PT A. | Akses ke PT A dicabut, namun `user_account` tetap dapat mengakses PT B di `ess`. |
| **TC-EMP-E05** | §4 | Upload dokumen *temporary* lalu form batal disimpan | Upload KTP ke RustFS → user tutup Dialog Edit tanpa Simpan. | File berstatus *temporary/orphan* dibersihkan otomatis oleh *cleanup job* ber-ShedLock (>24 jam). |
| **TC-EMP-E06** | §5 | Retry `POST /employees` dengan `Idempotency-Key` sama | Double-submit saat koneksi lambat. | Hanya 1 record `person`/`employment` yang terbuat; tidak ada error duplikasi palsu. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EMP-R01** | `BR-EMP-01`, `C-02` | Isolasi lintas `tenant` (IDOR PK `BIGINT`) | `HR_ADMIN` Tenant A mengakses `/employees/{id_tenant_B}` atau `/documents/{id_tenant_B}`. | Ditolak `404`/`403` oleh aplikasi & PostgreSQL RLS. |
| **TC-EMP-R02** | §2, `C-02` | `CLIENT_SUPERVISOR` (*outsourcing*) mengintip data sensitif | Supervisor Klien A request detail/dokumen karyawan penempatan Klien A, serta karyawan Klien B. | Klien A hanya tampil field operasional (tanpa gaji/rekening/NIK/NPWP/KK/SP/dokumen); Klien B ditolak `403`. |
| **TC-EMP-R03** | §2 | `EMPLOYEE` mencoba *unmask* / download dokumen karyawan lain | Manipulasi parameter `employeeId` atau `documentId` di `ess`. | Ditolak `403 Forbidden`. |
| **TC-EMP-R04** | §2, `BR-EMP-09` | `AUDITOR` membaca daftar karyawan | Buka grid & detail karyawan. | Seluruh PII (`NIK`, `NPWP`, rekening) tampil ter-masking secara default; *unmask* hanya boleh bila berizin & masuk `audit_log`. |
| **TC-EMP-R05** | §2.2 GEMINI | *Searchable combobox* `Employee`/`Company`/`Site` | Buka form `assignment` dengan 5.000 data karyawan. | Semua field master besar memakai *searchable combobox* (bukan `<select>` polos). |
