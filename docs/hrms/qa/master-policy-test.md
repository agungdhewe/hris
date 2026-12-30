# QA Test Scenarios: `hrms/master-policy`

- **Modul Acuan**: [`docs/hrms/modules/master-policy.md`](../modules/master-policy.md)
- **Status**: Draft (Siap Review)
- **Prioritas Cakupan v1**: 1 Perusahaan + uji dasar *Payroll Only* & isolasi multi-tenant/multi-`site`

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-MP-P01** | `BR-MP-01`, `BR-MP-02` | Tambah `company`, `site` Kantor Pusat, dan `tax_office` valid | Buat `company` → buat `tax_office` → buat `site` (`is_head_office = true`, `timezone = Asia/Jakarta`). | Tersimpan sukses (`201`), PK `BIGINT IDENTITY`, tercatat di `audit_log` dengan `tenant_id` & `company_id`. |
| **TC-MP-P02** | `BR-MP-01`, `BR-MP-02` | Pewarisan `tax_office` & konfigurasi hierarkis | Buat `site` cabang baru dengan `tax_office_id = NULL` & `company` tanpa override `attendance_cutoff_day`. | Resolusi efektif mengembalikan `tax_office` Kantor Pusat & `attendance_cutoff_day` global `tenant` (`20`). |
| **TC-MP-P03** | `BR-MP-02` | Override `tax_office` di cabang kota berbeda | Set `tax_office_id` cabang Surabaya ke KPP Surabaya, sementara 2 cabang Jakarta berbagi KPP Jakarta. | Resolusi cabang Surabaya mengembalikan KPP Surabaya; kedua cabang Jakarta mengembalikan KPP Jakarta yang sama. |
| **TC-MP-P04** | `BR-MP-05` | Aktifkan mode *Payroll Only* via `module_toggle` | Matikan modul `leave`, `attendance`, `shift`, `exit-clearance`, dan `ess` pada 1 `tenant`. | Sidebar Thymeleaf shell langsung menyembunyikan modul nonaktif; modul `payroll` tetap dapat diakses. |
| **TC-MP-P05** | `BR-MP-05` | UI adaptif untuk 1 `company` & 1 `site` | Login ke `tenant` dengan 1 `company` dan 1 `site`. | Pemilih `Company/Client` dan `Site` disembunyikan otomatis di UI. |
| **TC-MP-P06** | `BR-MP-06`, `BR-MP-07` | Tambah hari libur & kebijakan dengan `effective_date` masa depan | Tambah hari libur nasional & ubah toleransi telat jadi `15 mnt` efektif bulan depan (`OPEN`). | Tersimpan; transaksi bulan berjalan tetap memakai nilai lama sampai `effective_date` tercapai. |
| **TC-MP-P07** | `BR-MP-10` | Pindahkan status `is_head_office` ke `site` lain | Ubah flag `is_head_office = true` pada Cabang B. | Dalam 1 transaksi atomik, Cabang A menjadi `false` dan Cabang B menjadi `true`; audit log mencatat keduanya. |
| **TC-MP-P08** | `BR-MP-08` | Konfigurasi `pay_group` bulanan `pay_day = 31` | Simpan `pay_group` dengan `pay_day = 31` dan uji resolusi bulan Februari. | Tersimpan; tanggal bayar efektif Februari otomatis jatuh pada hari terakhir bulan (28/29 Feb). |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-MP-N01** | `BR-MP-03` | `timezone` IANA tidak valid atau UMK negatif | Kirim `timezone = "WIB/Jakarta"` atau `umk = -1000000`. | Ditolak `400 Bad Request` dengan pesan validasi inline; dialog Edit tetap terbuka. |
| **TC-MP-N02** | `BR-MP-04` | Kode bisnis duplikat | Buat `site_code` yang sudah ada di `company` yang sama. | Ditolak `409 Conflict` (unique constraint). |
| **TC-MP-N03** | `BR-MP-05` | Panggil endpoint API modul yang dinonaktifkan | Mode *Payroll Only*, hit langsung endpoint API `leave` via `fetch()`/`curl`. | Ditolak backend (`403`/`404`) walaupun dipanggil bypass UI. |
| **TC-MP-N04** | `BR-MP-06`, `BR-MP-07` | Ubah/hapus hari libur atau kebijakan di periode `LOCKED` | Ubah `holiday_calendar` atau `policy_setting` pada `effective_date` periode `LOCKED`. | Ditolak `409 Conflict`; data lama & snapshot payroll tidak berubah. |
| **TC-MP-N05** | `BR-MP-08` | Eskalasi `OVERDUE` aktif tanpa penerima | Aktifkan eskalasi `OVERDUE` tetapi kosongkan checklist penerima. | Ditolak `400 Bad Request` (wajib minimal 1 penerima). |
| **TC-MP-N06** | `BR-MP-09` | Kirim secret/SMTP/master key via API `policy_setting` | Kirim payload berisi key terlarang (`FIELD_ENCRYPTION_KEY_*`, `smtp_password`). | Ditolak `400 Bad Request` (DTO menolak field tak dikenal). |
| **TC-MP-N07** | §4 (Delete) | Coba `HARD_DELETE` `site`/`company`/`pay_group` yang sudah direferensikan | Request hapus pada `site` yang sudah dipakai `assignment`. | Ditolak `409 Conflict`; arahkan ke **`NON_AKTIF`** dengan alasan wajib. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-MP-E01** | §5 | Klik ganda / retry dengan `Idempotency-Key` sama | Kirim `POST /sites` dua kali dengan `Idempotency-Key` & payload sama; lalu ulangi dengan payload berbeda. | Payload sama mengembalikan hasil pertama (1 record saja); payload berbeda ditolak `409 Conflict`. |
| **TC-MP-E02** | `BR-MP-10`, §5 | Dua admin memindahkan `is_head_office` bersamaan | Dua request paralel memindahkan Kantor Pusat ke Cabang B dan Cabang C. | Lock transaksi menjamin hanya tepat **1 `site`** berstatus `is_head_office = true` setelah kedua request selesai. |
| **TC-MP-E03** | §5 | *Optimistic locking* pada `policy_setting` | Dua admin membuka form yang sama; Admin A simpan duluan, lalu Admin B tekan Simpan. | Admin B mendapat `409 Conflict` (data telah diubah pengguna lain); dialog tidak tertutup agar perubahan tidak hilang diam-diam. |
| **TC-MP-E04** | `BR-MP-04` | `SOFT_DELETE` hari libur lalu tambah ulang tanggal sama | Hapus lunak `holiday_calendar` tgl `17 Agu` (periode `OPEN`), lalu buat baru `17 Agu`. | Berhasil karena memakai *partial unique index* (`WHERE deleted_at IS NULL`); histori lama tetap ada di DB/audit. |
| **TC-MP-E05** | `BR-MP-03` | `site` lintas zona waktu (`Asia/Jakarta` vs `Asia/Jayapura`) | Simpan jadwal & kebijakan untuk 2 `site` beda 2 jam. | Semua timestamp audit tersimpan UTC; konversi tampilan & batas shift mengikuti `timezone` masing-masing `site`. |
| **TC-MP-E06** | §2.2 GEMINI | UX *busy state*, `Ctrl+S`, & `Esc` *Modal Stack* | Ubah form `site` (*dirty*), tekan `Esc` → lalu tekan `Ctrl+S` saat simpan berlangsung. | `Esc` memicu konfirmasi *"Buang perubahan?"*; tombol Simpan *disabled*, label *"Menyimpan..."*, `cursor: wait`; `Ctrl+S` kedua diabaikan saat *busy*. |

---

## 4. Skenario Peran / RBAC & Isolasi Multi-Tenant

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-MP-R01** | §2, `C-02` | Akses lintas `tenant` (anti-IDOR / RLS) | `SYSTEM_ADMIN` Tenant A mencoba `GET`/`PUT` `/companies/{id_tenant_B}` (menebak PK `BIGINT`). | Ditolak `404`/`403` oleh RBAC aplikasi **dan** terblokir oleh PostgreSQL RLS. |
| **TC-MP-R02** | §2 | `HR_ADMIN` mengubah `module_toggle` / `company` di luar scope | `HR_ADMIN` (hanya ditugaskan PT A) mencoba mengubah PT B atau mematikan modul global. | Ditolak `403 Forbidden`. |
| **TC-MP-R03** | §2 | `PAYROLL_OFFICER` mengubah kebijakan SP atau hari libur | Request `PUT` pada `disciplinary_level_policy` oleh `PAYROLL_OFFICER`. | Ditolak `403 Forbidden`; tetap diizinkan mengelola `pay_group` & override payroll. |
| **TC-MP-R04** | §2 | `CLIENT_SUPERVISOR` (*outsourcing*) akses `master-policy` | Coba buka halaman/API `master-policy` milik `employer_company_id`. | Ditolak `403 Forbidden`; hanya bisa menerima info kalender/`timezone` `site` kliennya via API `ess`. |
| **TC-MP-R05** | §2 | `AUDITOR` mencoba mutasi konfigurasi | `AUDITOR` membaca histori & mencoba `POST`/`PUT`/`DELETE`. | Baca sukses (`200`), semua mutasi ditolak `403 Forbidden`. |
| **TC-MP-R06** | §3.5 GEMINI | Dynamic `ORDER BY` SQLi whitelist pada grid `site` | Kirim parameter `?sort=id;DROP TABLE site--` pada list grid `site`. | Ditolak `400 Bad Request` atau diabaikan ke default sort whitelist; tidak pernah masuk konkatenasi SQL. |
