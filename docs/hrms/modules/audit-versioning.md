# Modul: Audit Log & Versioning (`hrms/audit-versioning`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Gelombang 1 — Fondasi)
- **Pemilik Bisnis**: Auditor / Compliance / System Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menyediakan jejak audit **append-only** yang terisolasi per `tenant`/`company` untuk seluruh aktivitas sensitif dan perubahan data kritikal pada `hrms` (serta aksi bisnis yang diteruskan dari `ess`), sekaligus menetapkan standar **riwayat versi (*effective-dating*)** bagi data master & transaksi historis.

### In-Scope (v1)
- Pencatatan terpusat **`audit_log`** yang bersifat **`IMMUTABLE`** (ditegakkan di level PostgreSQL).
- **UI & API penelusuran `audit_log`** (filter tanggal, aktor, `action`, `entity_type`, `entity_id`, `company_id`, `correlation_id`; *read-only*, tanpa aksi edit/hapus).
- Pencatatan khusus untuk ***unmask* PII** (`NIK`, `NPWP`, rekening, gaji) dan ***bulk export* CSV/Excel** (`H-07`).
- Pencatatan **delegasi & eskalasi approval** (`acted_by` + `delegated_from` / `escalated_from` — `P-07`, `H-05`).
- Export laporan `audit_log` terotorisasi (dan aksi export itu sendiri ikut dicatat di `audit_log`).
- Konvensi bersama *versioning* / *effective-dating* untuk modul lain.

### Out-of-Scope (v1)
- ***Application / Error Log* teknis (`5xx`, stack trace, latensi)** — ditulis sebagai structured JSON ke `stdout`/`stderr` dan dikumpulkan *log collector* (`GEMINI.md` Bag. 5), **bukan** disimpan di tabel `audit_log`.
- Sinkronisasi SIEM / log eksternal pihak ketiga (`openapi` fase 3).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`AUDITOR`** | *Read-only* & export `audit_log` (semua snapshot PII tetap ter-masking). **Dilarang** mengubah/menghapus log. | Sesuai `tenant_id` & `company_id` yang ditugaskan (RLS wajib). |
| **`SYSTEM_ADMIN`** | *Read-only* `audit_log` keamanan, login, RBAC, `module_toggle`, dan konfigurasi tenant. | Seluruh `company` dalam `tenant`-nya. |
| **`HR_ADMIN`** | *Read-only* terbatas untuk jejak audit entitas HR (`employee`, `mutation`, `disciplinary`, `leave`, `exit-clearance`) — `[TBD / PERLU DISKUSI]` apakah boleh melihat audit login/RBAC. | Terbatas `employer_company_id` yang ditugaskan. |
| **`PAYROLL_OFFICER`** | *Read-only* terbatas untuk jejak audit siklus payroll (`LOCK`, `REOPEN`, `PAID`, `PUBLISH`, `payroll_adjustment`). | Terbatas `employer_company_id` yang ditugaskan. |
| **`CLIENT_SUPERVISOR` / `EMPLOYEE`** | **Tidak ada akses** ke modul `audit-versioning`. | — |

---

## 3. Aturan Bisnis & Validasi

- **`BR-AUD-01` — Append-Only Ditegakkan di Database (`H-07`)**: Role database aplikasi (`hrms`) **hanya memiliki hak `INSERT` dan `SELECT`** pada tabel `audit_log` (tanpa `UPDATE`/`DELETE`/`TRUNCATE`), diperkuat dengan **PostgreSQL trigger** yang menolak setiap percobaan `UPDATE`/`DELETE` secara deterministik.
- **`BR-AUD-02` — Atribut Minimum Wajib (`GEMINI.md` 3.5, `H-07`)**: Setiap baris `audit_log` wajib berisi: `event_id` (PK `BIGINT IDENTITY`), `tenant_id`, `company_id` (NULL hanya untuk event level `tenant`/login sebelum pilih company), `occurred_at` (UTC `TIMESTAMPTZ`), `actor_id`, `actor_role`, `impersonator_or_delegate_id` (NULL bila aksi langsung), `action`, `entity_type`, `entity_id`, `before_snapshot` (JSONB termasking), `after_snapshot` (JSONB termasking), `reason`, `ip_address`, `user_agent`, dan `correlation_id`.
- **`BR-AUD-03` — Masking PII & Larangan Secret**: Dilarang menyimpan password, hash password, session ID, cookie, MFA secret, API key, token reset, `FIELD_ENCRYPTION_KEY`, isi file dokumen, atau PII penuh (`NIK`, `NPWP`, `nomor rekening`) di dalam `before_snapshot`/`after_snapshot`. Semua field sensitif wajib melewati *masking serializer* sebelum ditulis.
- **`BR-AUD-04` — Daftar Event Wajib Diaudit**:
  - Autentikasi: login sukses/gagal, logout, lockout, reset password, perubahan MFA, *instant revocation* session.
  - Otorisasi & konfigurasi: perubahan `role_assignment`, `module_toggle`, `company`/`site`/`tax_office`/`is_head_office`, `policy_setting`, `holiday_calendar`.
  - Data karyawan & dokumen: `CREATE`/`UPDATE`/`NON_AKTIF`/`REHIRE`, perubahan `bank_account`, upload/download/delete dokumen RustFS, ***unmask* PII**, dan ***bulk export* CSV/Excel**.
  - Workflow & disiplin: `Approve`/`REQUEST_REVISION`/`Reject`/delegasi/eskalasi, mutasi, SP (`CREATE`/`EXPIRED`/`REVOKED`/`WARN override`), `exit-clearance` (termasuk `override`/`WAIVED`).
  - Payroll: `CALCULATED`, `LOCKED`, `REOPEN`, `PAID`, `CLOSED`, `PUBLISH`/tarik slip gaji, `payroll_adjustment`, dan import batch payroll.
- **`BR-AUD-05` — Alasan Wajib pada Aksi Sensitif**: Aksi **`REQUEST_REVISION`**, **`REJECT`**, **`REOPEN`**, **override SP (`WARN`)**, **override `exit-clearance`**, **`WAIVED`**, **`NON_AKTIF`/`SOFT_DELETE`**, dan **`payroll_adjustment`** wajib mengisi kolom `reason` (tidak boleh kosong/whitespace).
- **`BR-AUD-06` — Transaksi & Anti-Palsu**: Penulisan `audit_log` untuk mutasi data berjalan **dalam transaksi DB yang sama** agar tidak pernah ada perubahan data tanpa jejak audit (*atomic*). Untuk event keamanan (seperti **login gagal**), audit tetap dicatat meski proses autentikasi ditolak.
- **`BR-AUD-07` — Standar *Versioning / Effective-Dating***: Entitas yang memengaruhi histori bisnis (`policy_setting`, `assignment`, `compensation`, `shift_assignment`, tabel tarif pajak `TER`/`PTKP`/`BPJS`, `site_umk_history`) menyimpan riwayat berbasis `effective_date` / `valid_from`–`valid_to` agar data masa lalu selalu dapat direkonstruksi.
- **`BR-AUD-08` — Whitelist Filter & Sorting**: Seluruh query pencarian & dynamic `ORDER BY` pada grid `audit_log` wajib memakai **whitelist kolom eksplisit** dan *paginasi wajib* (batas maksimum baris per halaman).

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Entitas bisnis utama**:
  - `audit_log` *(PK: `BIGINT GENERATED BY DEFAULT AS IDENTITY`, **PostgreSQL RLS** berdasarkan `tenant_id`)* — dirancang siap **partisi bulanan/tahunan** saat volume tumbuh (`[TBD / PERLU DISKUSI]` kebijakan partisi & retensi arsip).
- **Field sensitif / PII**: `before_snapshot` & `after_snapshot` (wajib **ter-masking**, bebas secret/PII penuh); `ip_address` & `user_agent` dibatasi sesuai RBAC.
- **Dokumen terkait (RustFS)**: tidak ada (export CSV/XLSX bersifat *streaming* terotorisasi atau file sementara ber-TTL singkat bila batch besar).
- **Kebijakan penghapusan data**:
  - `audit_log`: **`IMMUTABLE`** — **dilarang keras** `UPDATE`, `DELETE`, `SOFT_DELETE`, maupun `TRUNCATE` dari aplikasi. Pengarsipan data sangat tua (mis. >5–7 tahun) hanya dilakukan oleh prosedur DBA terotorisasi di luar aplikasi (`[TBD / PERLU DISKUSI]` masa retensi hukum).
- **Self-auditing**: aksi **`EXPORT` `audit_log`** wajib otomatis menulis baris baru ke `audit_log`.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: tidak memerlukan `Idempotency-Key` pada endpoint baca; setiap event penulisan mewarisi `correlation_id` transaksi induk (atau `event_id` unik) agar retry transaksi tidak menghasilkan audit ganda dari mutasi yang sama.
- **Konkurensi**: tabel `audit_log` murni `INSERT`-only tanpa `@Version` / row contention (`UPDATE`-free), sehingga aman untuk trafik paralel tinggi.
- **Dampak Lock Period**: `audit_log` **tidak** terblokir oleh `LOCKED`/`CLOSED` (justru aksi percobaan `REOPEN`, export, *unmask*, dan login tetap wajib tercatat selama/sesudah periode terkunci).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **Seluruh modul `hrms`**: wajib memanggil layanan `AuditLogService` terpusat (tidak menulis manual ke tabel tanpa *masking serializer*).
- **`ess`**: aksi bisnis penting dari `ess` (pengajuan, `Approve`/`REQUEST_REVISION`/`Reject`, delegasi, absensi `IN`/`OUT` override, download slip gaji) melewati API internal `hrms` dengan `X-Correlation-Id` (`C-01`), sehingga otomatis tercatat di `audit_log` `hrms` tanpa tabel `audit_log` terpisah di schema `ess` (`H-04`).
- **`openapi` (fase berikutnya)**: event integrasi eksternal yang memutasi data `hrms` tetap mencatat `actor_id` (API client) & `correlation_id` pada `audit_log`.

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Masa retensi aktif `audit_log` di PostgreSQL sebelum diarsipkan (mis. 5 tahun vs 7–10 tahun sesuai regulasi pajak/ketenagakerjaan).
- `[TBD / PERLU DISKUSI]` Strategi partisi tabel `audit_log` (per bulan vs per kuartal vs per tahun).
- `[TBD / PERLU DISKUSI]` Apakah `HR_ADMIN` boleh membaca `audit_log` login/keamanan, atau khusus `AUDITOR` & `SYSTEM_ADMIN`.
