# Modul: Manajemen Karyawan (`hrms/employee`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Gelombang 1 — Fondasi)
- **Pemilik Bisnis**: HR Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-31

---

## 1. Tujuan & Ruang Lingkup

Mengelola seluruh data induk karyawan dengan pemisahan **3 lapis** (`person` → `employment` → `assignment`) agar mendukung 4 skenario implementasi (1 perusahaan, *group* lintas perusahaan, *outsourcing*, dan konsultan *Payroll Only*), pemisahan akun login (`user_account`), rekening bank per `employment`, penyimpanan dokumen sensitif di **RustFS**, serta perlindungan enkripsi & masking PII.

### In-Scope (v1)
- Data **`person`** (identitas pribadi, NIK, NPWP, kontak, alamat, kontak darurat, foto profil).
- Data **`employment`** (hubungan kerja resmi dengan `employer_company_id`, `employee_code`, status kerja/kontrak, tanggal masuk/akhir, `pay_group_id`, status PTKP & kategori pajak `P-22`, rekening bank payroll `C-02`).
- Relasi tambahan **`employment_allowed_site`** (1 employee punya 1 site utama `assignment.site_id`, plus *allowed sites* bisa `> 1` untuk keperluan absensi) dan **`employment_allowed_company`** (1 perusahaan utama `employment.employer_company_id`, plus *allowed companies* bila diperlukan).
- Data **`assignment`** (penempatan kerja aktif pada `work_company_id` & `site_id`, 1 `unit_id` struktur organisasi, jabatan, atasan langsung, status `BENCH` untuk *outsourcing* — `H-06`).
- Akun **`user_account`** & *mapping* ke `person` (dipisahkan agar konsultan payroll, auditor, dan `CLIENT_SUPERVISOR` dapat login tanpa wajib menjadi karyawan payroll).
- Dokumen sensitif karyawan (KTP, KK, NPWP, kontrak, foto profil, dll.) di **RustFS** dengan *streaming proxy* terotorisasi (`P-19`, `H-07`).
- Alur ***Rehire*** (mantan karyawan bergabung kembali menggunakan `person` lama + `employment` baru — `H-06`).
- Mode ***Payroll Only*** dengan field minimal wajib (`H-06`).
- Fitur ***unmask* PII** & *export* data karyawan dengan audit wajib (`H-07`).

### Out-of-Scope (v1)
- Perubahan jabatan/unit/atasan ber-`effective_date` terjadwal (ditangani modul `mutation` & `career`).
- Self-service perubahan data pribadi oleh karyawan dengan approval berlapis (`[TBD / PERLU DISKUSI]` fase berikutnya).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`HR_ADMIN`** | CRUD `person`, `employment`, `assignment`, dokumen sensitif, *rehire*, *unmask* PII (tercatat di `audit_log`), dan *bulk export* sesuai izin. | `employer_company_id` yang ditugaskan (RLS `tenant_id`). |
| **`PAYROLL_OFFICER`** | Baca `person`/`employment`/`assignment`, kelola rekening bank, `pay_group`, status PTKP/kategori pajak; *unmask* PII terbatas kebutuhan payroll (diaudit). | `employer_company_id` yang ditugaskan. |
| **`CLIENT_SUPERVISOR`** *(Outsourcing)* | **Read-only terbatas** (nama, kode, jabatan, `site`, kontak kerja). **Dilarang** melihat gaji, rekening, NIK/NPWP/KK, SP, dokumen pribadi, atau histori klien lain (`C-02`). | `work_company_id` & `site_id` aktif saat ini saja. |
| **`AUDITOR`** | *Read-only* dengan PII **default ter-masking**; *unmask* hanya bila memiliki izin khusus & selalu masuk `audit_log`. | Sesuai `tenant_id` / `company_id`. |
| **`EMPLOYEE`** | Baca profil & dokumen pribadinya sendiri lewat API `ess` (data sensitif ter-masking sesuai kebijakan). | `own data` saja (`employment_id` aktif). |

---

## 3. Aturan Bisnis & Validasi

- **`BR-EMP-01` — Pemisahan 3 Lapis & Isolasi**: `person` menyimpan identitas orang; `employment` mengikat hubungan kerja ke `employer_company_id`; `assignment` mengikat penempatan operasional ke `work_company_id` dan `site_id` (`P-23`). Seluruh query dilindungi filter aplikasi + **PostgreSQL RLS (`tenant_id`)** (`C-02`).
- **`BR-EMP-02` — Uniqueness & Kode Bisnis**:
  - `employee_code` unik per `(tenant_id, employer_company_id, employee_code)`.
  - `NIK` (nilai ternormalisasi) dicek duplikat dalam **`tenant_id`** yang sama menggunakan **`_blind_index`** (`HMAC-SHA256(key, tenant_id + ":" + field_name + ":" + normalized_value)` — `C-03`).
- **`BR-EMP-03` — Field Minimal Mode *Payroll Only* (`H-06`)**: Pada `tenant`/`company` yang mengaktifkan mode *Payroll Only*, `assignment` (`unit_id`, `position_id`, `shift_id`, `work_company_id`) boleh **`NULL`**. Wajib minimal: `person` (nama, NIK), `employment` (`employer_company_id`, `employee_code`, `join_date`, `employment_status`, `pay_group_id`, `tax_category`, `ptkp_status`), serta rekening bank / metode bayar.
- **`BR-EMP-04` — Rekening Bank pada `employment` (`C-02`)**: Rekening bank payroll melekat pada `employment` (bukan tunggal di `person`), sehingga karyawan dengan >1 `employment` pada skenario *group* dapat menggunakan rekening bank berbeda di tiap perusahaan. Perubahan rekening bank wajib tercatat di `audit_log`.
- **`BR-EMP-05` — Pemisahan `user_account`**: `user_account` dapat berdiri sendiri (untuk `SYSTEM_ADMIN`, konsultan payroll, `AUDITOR`, `CLIENT_SUPERVISOR`) maupun ditautkan ke `person`. Password di-hash **Argon2id** (`P-02`). Penonaktifan 1 `employment` tidak mematikan `user_account` bila `person` masih memiliki `employment`/`assignment` aktif lain dalam `tenant` yang sama (`P-12`).
- **`BR-EMP-06` — Alur *Rehire* (`H-06`)**: Mantan karyawan yang kembali bekerja **wajib me-*reuse* `person`** yang sama (terdeteksi via `blind_index` NIK) dan membuat **`employment` baru** (dengan `employee_code` sesuai kebijakan). Akun `user_account` direaktivasi dengan isolasi ketat riwayat slip gaji antar `employment` lama dan baru.
- **`BR-EMP-07` — Status `BENCH` (*Outsourcing*, `H-06`)**: Bila `assignment` klien berakhir sementara kontrak `employment` masih aktif, karyawan berstatus **`BENCH`** (tidak terikat `work_company_id` klien; gaji pokok tetap jalan, tunjangan klien berhenti).
- **`BR-EMP-08` — Validasi Dokumen Upload (RustFS, `P-19`, `H-07`)**:
  - Bucket privat, object key **UUID acak + prefix `tenant_id`** (tanpa NIK/nama file asli).
  - Batas ukuran default (*configurable*): **foto profil maks 2 MB** (`jpg/jpeg/png/webp`), **dokumen maks 5 MB** (`pdf/jpg/jpeg/png`).
  - Wajib validasi **magic bytes / MIME aktual** (bukan hanya ekstensi).
  - Bila malware scan (**ClamAV**) aktif: status file `PENDING_SCAN → CLEAN / INFECTED`; download diblokir sampai berstatus `CLEAN`.
  - Download/preview melalui **streaming proxy terotorisasi** backend dengan header `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`, dan `Content-Disposition: attachment` untuk file non-preview aman.
- **`BR-EMP-09` — Masking, *Unmask* & Enkripsi PII (`P-19`, `C-03`, `H-07`)**:
  - `NIK`, `NPWP`, dan `nomor rekening` disimpan memakai struktur `_value`, `_key_version`, `_blind_index`, dan `_blind_index_key_version` (AES-256-GCM saat `FIELD_ENCRYPTION_ENABLED=true` di runtime).
  - Di UI grid & API list, nilai PII **selalu tampil ter-masking** (mis. `3171********0001`). Aksi ***unmask*** satu nilai memerlukan hak akses khusus, menampilkan data sementara, dan **wajib masuk `audit_log`**.
- **`BR-EMP-10` — Validasi Tanggal & Status**: `end_date` (jika diisi) wajib `>= join_date`. Tidak boleh ada >1 `assignment` utama aktif secara bersamaan untuk 1 `employment` (overlap `valid_from`–`valid_to` ditolak).

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Entitas bisnis utama** *(PK: `BIGINT GENERATED BY DEFAULT AS IDENTITY`, seluruh tabel ber-`tenant_id` dengan **PostgreSQL RLS**)*:
  - `user_account`, `role_assignment` (`scope_type`: `OWN`, `DIRECT_REPORTS`, `UNIT`, `WORK_COMPANY`, `EMPLOYER_COMPANY`, `TENANT`)
  - `person`, `person_emergency_contact`, `person_document`
  - `employment`, `employment_bank_account`
  - `assignment` (`valid_from`, `valid_to`, `is_primary`, `status`: `ACTIVE`/`BENCH`/`ENDED`)
  - `employment_allowed_site` (multi-site absensi tambahan ber-`valid_from`/`valid_to`)
  - `employment_allowed_company` (multi-perusahaan tambahan ber-`valid_from`/`valid_to`)
- **Field sensitif / PII**: `nik_*`, `npwp_*`, `bank_account_number_*` (dukungan enkripsi kolom runtime `P-19`), serta `no_kk`, `bpjs_kes_no`, `bpjs_tk_no`, telepon/alamat pribadi (wajib masking UI/log; cakupan enkripsi tambahan `[TBD / PERLU DISKUSI]`).
- **Dokumen terkait (RustFS)**: foto profil (`doc_category = 'PROFILE_PHOTO'`), KTP, KK, NPWP, kontrak kerja, ijazah/sertifikat, lampiran lainnya.
  - **Data sample foto (`dev` only)**: tersedia koleksi sample `shared-db/pic/<employee_id>.jpg` (`1.jpg`–`153.jpg`). Saat seeding environment `dev`, foto tersebut diunggah ke **bucket privat RustFS** (tetap memakai object key **UUID acak + prefix `tenant_id`**, `scan_status = 'CLEAN'`, bukan diserve langsung dari filesystem `shared-db/pic/`) dan ditautkan sebagai `person_document` kategori `PROFILE_PHOTO` melalui *streaming proxy* terotorisasi (`P-19`, `H-07`).
- **Kebijakan penghapusan data**:
  - `person`, `employment`, `assignment`, `employment_bank_account`, `user_account`: **`NON_AKTIF`** / terminasi resmi — **dilarang `HARD_DELETE`** (menjaga integritas histori payroll, pajak, SP, dan audit).
  - `person_document`: **`SOFT_DELETE`** (`deleted_at`, `deleted_by`, `delete_reason`) untuk dokumen yang sudah terhubung ke `employment` aktif; **`HARD_DELETE`** hanya untuk file *temporary* upload yang batal disimpan (dibersihkan *scheduled cleanup job* ber-ShedLock >24 jam — `M-01`).
  - `person_emergency_contact`: **`SOFT_DELETE`**.
- **Audit log & versioning**: wajib mencatat setiap perubahan data `person`/`employment`/`assignment`/`bank_account`/`role_assignment`, upload/download/delete dokumen, **aksi *unmask* PII**, ***bulk export* CSV/Excel**, proses *rehire*, serta pencabutan akses/session.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: semua endpoint `POST`/`PUT`/`PATCH`/`DELETE` dan upload dokumen wajib memakai `Idempotency-Key`.
- **Konkurensi**: optimistic locking (`@Version`) pada `person`, `employment`, `assignment`, dan `employment_bank_account`. Transisi pembuatan/perubahan `assignment` utama dijalankan dalam transaksi terkunci per `employment_id` untuk mencegah 2 assignment utama overlap.
- **Dampak Lock Period**: perubahan `employment` (`pay_group_id`, `ptkp_status`, `tax_category`, `bank_account`) atau `assignment` (`site_id`/`work_company_id`) yang berlaku mundur ke `payroll_period` berstatus `LOCKED`/`CLOSED` tunduk pada **`P-08`** (ditolak default; hanya via `REOPEN` pada `LOCKED` belum `PAID`, dan dilarang mengubah histori `PAID`).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **Modul lain di `hrms`**: fondasi wajib untuk `onboarding`, `shift`, `attendance`, `leave`, `career`, `mutation`, `disciplinary`, `exit-clearance`, `compensation-benefit`, dan `payroll`.
- **`ess`**: membaca profil, dokumen pribadi, daftar `employment` aktif (*company/employment switcher* jika >1 — `H-06`), serta status akses (*instant revocation* lewat index Redis `user_sessions:{tenantId}:{userId}` saat terminasi mendadak — `C-01`). Tidak ada tabel karyawan yang diduplikasi di schema `ess` (`H-04`).
- **`openapi` (fase berikutnya)**: DTO karyawan eksternal hanya mengekspos field sesuai scope client (tanpa PII terenkripsi mentah kecuali disepakati khusus).

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Apakah `no_kk`, `bpjs_kes_no`, dan `bpjs_tk_no` ikut dienkripsi level kolom seperti `NIK`/`NPWP`/rekening (`L-03`) atau cukup RBAC + masking UI/log.
- `[TBD / PERLU DISKUSI]` Format penomoran otomatis `employee_code` (manual vs auto-pattern per `company`).
- `[TBD / PERLU DISKUSI]` Durasi retensi dokumen pribadi & file *backup* eks-karyawan sesuai kebijakan hukum perusahaan.
