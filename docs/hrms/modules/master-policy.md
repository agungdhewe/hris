# Modul: Master Organisasi, Kalender & Kebijakan (`hrms/master-policy`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Gelombang 1 — Fondasi)
- **Pemilik Bisnis**: HR Admin / System Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan pemilik resmi)
- **Tanggal Pembaruan**: 2026-12-31

---

## 1. Tujuan & Ruang Lingkup

Menjadi pusat konfigurasi organisasi, isolasi multi-tenant/multi-company/multi-`site`, lokasi pelaporan pajak (`tax_office`), *feature toggle* (mendukung 4 skenario implementasi termasuk mode *Payroll Only*), kalender kerja & hari libur, serta kebijakan hierarkis lintas modul (`tenant` global → override `company` → override `site`/`pay_group`/`shift`).

### Pemisahan Menu Organisasi & Dynamic Menu RBAC (`V8`)
- Menu organisasi dipecah menjadi 3 menu terpisah:
  - **Perusahaan (`company`)** — dikelola **`SYSTEM_ADMIN`**. Halaman detail perusahaan menampilkan pasangan perusahaan dengan daftar struktur organisasi (`org_unit`) hierarkis miliknya.
  - **Site / Lokasi Kerja (`site`)** — dikelola **`HR_ADMIN`** (dan `SYSTEM_ADMIN`); 1 site terikat 1 perusahaan (`site.company_id`).
  - **Struktur Organisasi (`orgUnit`)** — dikelola **`HR_ADMIN`** (dan `SYSTEM_ADMIN`); hierarkis (`parent_unit_id`), 1 struktur terikat 1 perusahaan (`org_unit.company_id`).
- **Hak Akses Menu Dinamis (`roleAccess`)** — dikelola khusus **`SYSTEM_ADMIN`** melalui tabel `app_menu` & `role_menu_permission` (with guardrail anti-self-lockout & isolasi data backend tetap dikunci).

### In-Scope (v1)
- Manajemen **`tenant`**, **`company`** (`INTERNAL` / `CLIENT`), **`site`** (kantor pusat/cabang/toko, `is_head_office`, kota, `timezone` IANA, referensi UMK), dan **`tax_office`** (`kpp_code`, `kpp_name`, `npwp_branch`, `nitku`).
- **`module_toggle` / *feature flags*** per `tenant`/`company` (mis. mengaktifkan/menonaktifkan modul HR non-payroll, `ess`, `overtime` workflow vs upload, `exit-clearance`, dll.).
- **Kalender kerja & hari libur nasional/perusahaan** (dengan dukungan *override* per `company`/`site`).
- **Kebijakan hierarkis (`policy_setting`)**:
  - Absensi & toleransi (`P-20`, `H-03`), mode istirahat (`NONE` / `LOG_ONLY` / `DEDUCT_EXCESS` / `DEDUCT_ACTUAL`).
  - SLA approval, backdate, eskalasi `OVERDUE`, batas `NEED_REVISION`, delegasi, dan multi-level approval (`P-05`–`P-07`, `H-05`).
  - Skema & dampak SP (`P-10`), template checklist `exit-clearance` & opsi *override* (`P-11`), serta akses pasca exit (`P-12`).
  - Jadwal `attendance_cutoff` vs `pay_period` vs `pay_date` (`P-13`), prorata & pembulatan (`P-14`), rilis slip gaji (`P-16`), dan otorisasi `REOPEN` (`P-08`).
  - Konfigurasi notifikasi email (event aktif, *sender name*, `reply-to` — `4.6`).
- **Master `pay_group`** (kelompok penggajian per `company`).

### Out-of-Scope (v1)
- Pembuatan **kunci enkripsi PII / `FIELD_ENCRYPTION_KEY`** (wajib di *runtime env* / KMS sesuai [`docs/enkripsi-data.md`](../../enkripsi-data.md), **bukan** di DB/UI).
- Kredensial **SMTP / provider email** (wajib di *runtime env* / Secret Manager sesuai [`GEMINI.md`](../../../GEMINI.md) 4.5).
- Billing / invoice klien *outsourcing* (`P-21`).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`SYSTEM_ADMIN`** | Kelola `tenant`, **`company`**, `tax_office`, `module_toggle`, **`roleAccess`** (hak akses menu dinamis), serta kebijakan global `tenant`. Juga dapat mengelola `site` & `org_unit`. | Seluruh `company` & `site` dalam `tenant`-nya saja (isolasi `RLS` wajib). |
| **`HR_ADMIN`** | Kelola **`site`**, **`org_unit`**, kalender/hari libur, dan kebijakan HR (`leave`, absensi, SLA, delegasi, SP, `exit-clearance`). *Read-only* pada `company`. | Terbatas pada `employer_company_id` yang ditugaskan. |
| **`PAYROLL_OFFICER`** | Baca kalender/UMK/`tax_office`; kelola `pay_group` dan *override* kebijakan payroll (`P-13`, `P-14`, `P-16`, `P-08`). | Terbatas pada `employer_company_id` yang ditugaskan. |
| **`CLIENT_SUPERVISOR`** *(Outsourcing)* | **Tidak ada akses tulis**; hanya baca kalender & zona waktu `site` kliennya (via `ess`/API internal). | Terbatas pada `work_company_id` & `site_id` aktif miliknya. |
| **`AUDITOR`** | *Read-only* seluruh konfigurasi & riwayat perubahannya (`audit_log`). | Sesuai `tenant_id` / `company_id` yang ditugaskan. |
| **`EMPLOYEE`** | Tidak dapat mengakses menu `master-policy`; hanya menerima parameter efektif (mis. jam shift, hari libur) lewat API `ess`. | Data penempatan aktif sendiri. |

---

## 3. Aturan Bisnis & Validasi

- **`BR-MP-01` — Hierarki Isolasi & Pewarisan**: Urutan struktur wajib `tenant` → `company` → `site` → `tax_office`. Resolusi konfigurasi mengikuti fallback hierarkis (**spesifik** `shift`/`pay_group`/`site` → **`company`** → **global `tenant`**); bila level bawah tidak diset (`NULL`), sistem otomatis mewarisi nilai level di atasnya (`P-13`, `P-14`, `P-16`, `P-20`).
- **`BR-MP-02` — Kantor Pusat & Default `tax_office`**: Setiap `company` aktif wajib memiliki **tepat 1 `site` dengan `is_head_office = true`**. Beberapa `site` di 1 kota dapat berbagi 1 `tax_office_id` yang sama; bila `site.tax_office_id` kosong (`NULL`), sistem otomatis menggunakan `tax_office_id` milik Kantor Pusat (`P-23`).
- **`BR-MP-03` — Validasi `timezone` & UMK**: `site.timezone` wajib memakai pengenal IANA valid (mis. `Asia/Jakarta`, `Asia/Makassar`, `Asia/Jayapura`). Nilai UMK (bila diisi) wajib `>= 0` dengan skala `BigDecimal` valid dan memiliki `effective_date` (`P-21`, `P-23`).
- **`BR-MP-04` — Uniqueness Kode Bisnis**: `company_code`, `site_code`, `tax_office_code`, dan `pay_group_code` wajib unik dalam scope-nya (`UNIQUE (tenant_id, company_code)`, `UNIQUE (company_id, site_code)`, dst.) dengan *partial unique index* bila `SOFT_DELETE` dipakai (`M-01`).
- **`BR-MP-05` — *Module Toggle* & UI Adaptif**: Menonaktifkan modul (mis. mode *Payroll Only*) langsung menyembunyikan menu di Thymeleaf shell & **menolak request API** modul tersebut (`403`/`404` di backend, bukan hanya menyembunyikan UI). Pemilih `company`/`site` di UI otomatis disembunyikan bila `tenant` hanya memiliki 1 `company` / `company` hanya memiliki 1 `site` (`P-23`).
- **`BR-MP-06` — Effective-Dating Kebijakan & Kalender**: Setiap perubahan kebijakan kritikal (toleransi absensi, SLA, `cutoff`, prorata, pembulatan, SP, `exit-clearance`, hari libur) wajib memiliki **`effective_date`** eksplisit. Perubahan pada rentang tanggal yang sudah masuk `payroll_period` berstatus `LOCKED` atau `CLOSED` **wajib ditolak** (atau tidak mengubah *immutable snapshot* payroll yang sudah `CALCULATED`/`LOCKED` — `C-04`).
- **`BR-MP-07` — Validasi Hari Libur**: Hari libur tidak boleh memiliki duplikat tanggal pada scope `(tenant_id, company_id, site_id, holiday_date)`. Penambahan/perubahan hari libur pada periode `LOCKED`/`CLOSED` ditolak; perubahan pada periode `OPEN` memicu penandaan rekonsiliasi ulang jadwal/cuti terkait.
- **`BR-MP-08` — Validasi Nilai Kebijakan**:
  - Durasi/toleransi (`in_window_minutes`, `out_window_minutes`, `late_grace_minutes`, `early_leave_grace_minutes`, `max_backdate_days`, `max_delegation_days`, `post_exit_readonly_days`, `sla_value`) wajib `>= 0` (dan batas wajar maksimum).
  - `attendance_cutoff_day` dan `pay_day` pada jadwal bulanan wajib `1–31` (bila melebihi hari terakhir bulan, mis. `31` di Februari, sistem menyesuaikan ke **hari terakhir bulan**).
  - Daftar penerima eskalasi `OVERDUE` (`P-06`) wajib minimal 1 opsi bila eskalasi diaktifkan.
- **`BR-MP-09` — Tidak Ada *Hardcode* Rahasia / Kunci**: Endpoint `master-policy` dilarang menerima atau menyimpan master key enkripsi PII, kredensial SMTP, atau secret API pihak ketiga.
- **`BR-MP-10` — Konflik & Validasi `is_head_office`**: Mengubah `is_head_office` ke `site` lain dilakukan secara **atomik dalam 1 transaksi** (menurunkan flag lama dan menaikkan flag baru) agar tidak pernah ada 0 atau 2 Kantor Pusat aktif.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Entitas bisnis utama** *(PK: `BIGINT GENERATED BY DEFAULT AS IDENTITY`, seluruh tabel ber-`tenant_id` dengan **PostgreSQL RLS** kecuali `tenant` itu sendiri)*:
  - `tenant`, `company` (`company_type`: `INTERNAL`/`CLIENT`), `site`, `tax_office`, `site_umk_history`
  - `module_toggle` (`module_code`, `is_enabled`)
  - `holiday_calendar` (`holiday_date`, `holiday_type`, `name`, `company_id` NULL, `site_id` NULL)
  - `pay_group` (`frequency`, `attendance_cutoff_day`, `pay_day`, `holiday_pay_date_rule`)
  - `policy_setting` (parameter hierarkis ber-`effective_date`)
  - `disciplinary_level_policy` (`P-10`), `exit_clearance_template` (`P-11`)
- **Field sensitif / PII**: `npwp_branch` & `nitku` pada `tax_office` (bukan PII perorangan, tetapi informasi entitas bisnis yang dibatasi sesuai RBAC).
- **Dokumen terkait (RustFS)**: tidak ada dokumen karyawan sensitif. *(Opsional logo `company` untuk kop slip gaji PDF — disimpan di bucket privat RustFS dengan validasi `jpg/png/webp` maks 2 MB & *magic bytes*).*
- **Kebijakan penghapusan data**:
  - `tenant`, `company`, `site`, `tax_office`, `pay_group`, `disciplinary_level_policy`, `exit_clearance_template`: **`NON_AKTIF`** (`is_active = false`) — dilarang `HARD_DELETE` bila sudah direferensikan `employment`/`assignment`/`payroll_run`.
  - `holiday_calendar`: **`SOFT_DELETE`** (`deleted_at`, `deleted_by`, `delete_reason`) hanya bila tanggal berada di periode `OPEN`; dilarang dihapus bila periode `LOCKED`/`CLOSED`.
  - `policy_setting` (versi masa depan yang belum pernah berlaku/`effective_date > today`): **`SOFT_DELETE`** atau **`HARD_DELETE`** hanya untuk draft belum aktif; versi yang sudah pernah berlaku: **`IMMUTABLE`** (ganti dengan baris `effective_date` baru).
  - `logo company` (jika ada, diganti/dibatalkan): file lama di RustFS ditandai untuk *cleanup job* setelah tidak direferensikan.
- **Audit log & versioning**: setiap `CREATE`, `UPDATE`, `NON_AKTIF`, `DELETE`, dan perubahan `module_toggle` / `is_head_office` / `tax_office_id` wajib mencatat `before_snapshot` & `after_snapshot` di `audit_log` beserta `tenant_id`, `company_id`, `actor_id`, `reason`, dan `correlation_id`.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: semua mutasi (`POST`/`PUT`/`PATCH`/`DELETE`) pada `master-policy` wajib menyertakan `Idempotency-Key` (mencegah duplikasi `company`/`site`/`pay_group`/`holiday` akibat klik ganda).
- **Konkurensi**:
  - Gunakan optimistic locking (`@Version`) pada `company`, `site`, `tax_office`, `pay_group`, dan `policy_setting`.
  - Perubahan `is_head_office` dan penetapan `tax_office` default dilakukan dalam satu transaksi dengan `SELECT ... FOR UPDATE` pada baris `company`.
- **Dampak Lock Period**: perubahan `holiday_calendar`, `policy_setting`, `pay_group`, atau `site_umk_history` dengan `effective_date` yang jatuh pada `payroll_period` berstatus `LOCKED`/`CLOSED` **wajib ditolak** (`409 Conflict`).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **Modul lain di `hrms`**: menjadi sumber kebenaran bagi `employee` (`company`, `site`, `tax_office`, `pay_group`), `shift` & `attendance` (`timezone`, toleransi, hari libur, istirahat), `leave` (SLA, basis hari kerja), `disciplinary` (`P-10`), `exit-clearance` (`P-11`), `payroll` (cutoff, prorata, pembulatan, rilis slip, `tax_office` snapshot), dan `notification_outbox` (event email aktif).
- **`ess`**: membaca konfigurasi efektif melalui API internal `hrms` (nama `company`/`site`, daftar modul aktif untuk menyembunyikan menu nonaktif, hari libur, toleransi, dan `company_count`/`site_count` untuk UI adaptif). Tidak ada tabel `master-policy` yang diduplikasi di schema `ess` (`H-04`).
- **`openapi` (fase berikutnya)**: DTO/event perubahan struktur organisasi (`company`, `site`, `holiday`) menyertakan `effective_date` & `timezone` IANA.

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Penamaan jabatan resmi pemilik bisnis `master-policy`.
- `[TBD / PERLU DISKUSI]` Apakah perubahan `policy_setting` memakai *typed table* per domain atau JSONB ber-skema tervalidasi (rekomendasi awal: *typed table* untuk parameter payroll/pajak agar aman query & migrasi — selaras catatan `review-business-rules.md` Bag. 4.1 #2).
- `[TBD / PERLU DISKUSI]` Apakah logo `company` untuk kop PDF slip gaji masuk v1 atau fase lanjut.
