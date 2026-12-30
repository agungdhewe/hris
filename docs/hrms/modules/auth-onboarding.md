# Modul: Autentikasi, Onboarding User & Reset Password (`hrms/auth-onboarding`)

- **Status**: Draft (Disepakati — Diadaptasi dari pola POS `onboarding.md`)
- **Versi Cakupan**: v1 (Gelombang 1 — Fondasi)
- **Pemilik Bisnis**: System Admin / HR Admin
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Mengelola **login** (stateful Redis session + `HttpOnly` cookie + MFA role berprivilese tinggi — `P-02`), **undangan user (`user_invitation`)** (baik dari data karyawan **`employee`** maupun non-karyawan seperti konsultan payroll/`AUDITOR`/`CLIENT_SUPERVISOR`), **aktivasi mandiri (*self-onboarding*)**, **kebijakan *strong password***, dan **lupa/reset password**.

### In-Scope (v1)
- Login & logout (`hrms` dan `ess` dengan namespace Redis & idle timeout terpisah).
- Manajemen undangan user: **Create Invite** (termasuk tombol **`Invite User`** pada detail karyawan bila `user_account` belum ada), list undangan + status `notification_outbox` (`PENDING`/`SENT`/`FAILED`), **Resend** (token lama otomatis gugur), dan **Revoke**.
- Halaman publik terproteksi *rate limit* Redis: aktivasi undangan (`/onboarding`), lupa password (`/forgot-password`), dan reset password (`/reset-password`).
- Validasi ***strong password*** di frontend (checklist real-time) & backend (`PasswordPolicyValidator`).
- Penegakan **MFA wajib** (`HR_ADMIN`, `PAYROLL_OFFICER`, `SYSTEM_ADMIN` — `P-02`) setelah aktivasi/onboarding.

### Out-of-Scope (v1)
- Self-registration publik tanpa undangan (dilarang keras di HRIS).
- SSO / OIDC eksternal (fase berikutnya).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`SYSTEM_ADMIN`** | Kelola undangan untuk seluruh peran dalam `tenant` (termasuk non-karyawan: konsultan, `AUDITOR`, `CLIENT_SUPERVISOR`), resend, revoke. | Seluruh `tenant_id` (RLS wajib). |
| **`HR_ADMIN`** | Kirim **`Invite User`** dari data `employee` (karyawan yang belum memiliki `user_account`) untuk role non-privilese (`EMPLOYEE`, atasan). | Terbatas `employer_company_id` yang ditugaskan. |
| **Publik (tanpa login)** | Hanya endpoint allowlist eksplisit: `/login`, `/onboarding`, `/forgot-password`, `/reset-password` (dilindungi validasi token `SHA-256` & rate limiting Redis). | Hanya token miliknya yang valid. |

---

## 3. Aturan Bisnis & Validasi

- **`BR-AUTH-01` — Invite dari Data `employee` & Non-Karyawan**:
  - Pada detail karyawan (`person`/`employment`), bila `user_account` belum ada, tombol **`Invite User`** otomatis mengisi `person_id`, nama, dan email dari data `person`.
  - Untuk non-karyawan (konsultan payroll, `AUDITOR`, `CLIENT_SUPERVISOR`), `person_id` boleh **`NULL`** dan admin mengisi email & target `role_assignment` (`role_code`, `scope_type`, `scope_company_id`, `scope_site_id`, `scope_unit_id`).
  - Email wajib valid, dinormalisasi (`trim` + lowercase), dan ditolak `409 Conflict` bila sudah terdaftar di `user_account` (`tenant_id`) atau masih ada undangan `PENDING`.
- **`BR-AUTH-02` — Token Undangan & Reset Password (Aman)**:
  - Token dibuat dengan `SecureRandom` (32 byte Base64URL). **Database hanya menyimpan hash `SHA-256` (`token_hash`)**; token mentah hanya dikirim via email.
  - Masa berlaku undangan: default **24–72 jam** (*configurable*). Masa berlaku reset password: **15–30 menit** (*configurable*, `GEMINI.md` §4.5).
  - *Resend* undangan atau permintaan reset baru otomatis menonaktifkan token aktif sebelumnya.
- **`BR-AUTH-03` — Pengiriman Email Async (`notification_outbox`)**:
  - Dilarang memanggil SMTP sinkron di dalam `@Transactional`. Simpan token dan entri **`notification_outbox`** dalam satu transaksi DB (`GEMINI.md` §4.5).
  - Isi email memuat tombol CTA + **URL copy-paste manual** serta masa berlaku link (tanpa PII sensitif/nominal gaji).
- **`BR-AUTH-04` — Aturan *Strong Password* (Onboarding & Reset)**:
  - Panjang minimal **8 karakter** (*configurable* via `app.security.password.min-length`; disarankan lebih tinggi untuk role berprivilese tinggi).
  - Wajib mengandung: huruf kecil (`a-z`), huruf besar (`A-Z`), angka (`0-9`), dan simbol/tanda baca; **dilarang mengandung spasi** (`\s`).
  - Divalidasi di frontend **dan** wajib divalidasi ulang di backend (`400 Bad Request`).
  - Hashing password wajib menggunakan **Argon2id** (`P-02`).
- **`BR-AUTH-05` — Penyelesaian Onboarding (`ACCEPTED`)**:
  - Input: `full_name`, `username` (`^[A-Za-z0-9._-]{3,30}$`, unik *case-insensitive* per `tenant_id`), dan `password`.
  - Dalam 1 transaksi: buat `user_account` (tautkan `person_id` bila dari `employee`), buat `role_assignment` dari target undangan, ubah status `user_invitation` → `ACCEPTED`, dan catat `USER_ONBOARDED` di `audit_log`.
  - Role berprivilese tinggi (`HR_ADMIN`, `PAYROLL_OFFICER`, `SYSTEM_ADMIN`) wajib langsung diarahkan untuk **setup MFA** sebelum akses penuh (`P-02`).
- **`BR-AUTH-06` — Lupa & Reset Password (Anti-User Enumeration)**:
  - Input: **`tenant_code`** *(disembunyikan/auto-fill otomatis bila deployment single-tenant atau memakai subdomain)* + `email` / `username`.
  - **Tidak menampilkan *masked email* dari `username`** agar tidak memudahkan *user enumeration*. Sistem **selalu mengembalikan pesan netral yang sama** (*"Jika data cocok, tautan reset telah dikirim ke email terdaftar"*) + rate limiting Redis.
  - Setelah reset berhasil: update `password_hash` (Argon2id), isi `used_at`, **cabut seluruh session aktif user di Redis (`user_sessions:{tenantId}:{userId}` — `C-01`)** lintas `hrms` & `ess`, catat `PASSWORD_RESET` di `audit_log`, dan arahkan ke `/login?reset=success` (**wajib login ulang**).

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Entitas bisnis utama** *(PK: `BIGINT GENERATED BY DEFAULT AS IDENTITY`, RLS `tenant_id`)*:
  - `user_invitation` (`tenant_id`, `person_id` NULL, `email`, `role_code`, `scope_type`, `scope_company_id`/`scope_site_id`/`scope_unit_id` NULL, `token_hash CHAR(64) UNIQUE`, `status`: `PENDING`/`ACCEPTED`/`EXPIRED`/`REVOKED`, `expires_at` TIMESTAMPTZ, `invited_by` FK `user_account`, `accepted_user_id` FK NULL, `accepted_at` TIMESTAMPTZ)
  - `password_reset_token` (`tenant_id`, `user_account_id` FK, `token_hash CHAR(64) UNIQUE`, `expires_at` TIMESTAMPTZ, `used_at` TIMESTAMPTZ NULL, `request_ip` INET)
- **Kebijakan penghapusan data**:
  - `user_invitation`: **`IMMUTABLE`** (tidak `HARD_DELETE`; pembatalan memakai status **`REVOKED`**).
  - `password_reset_token`: historis; token kedaluwarsa/terpakai boleh dibersihkan job terjadwal ber-ShedLock setelah masa retensi audit.
- **Audit log**: `USER_INVITED`, `USER_INVITE_RESENT`, `USER_INVITE_REVOKED`, `USER_ONBOARDED`, `PASSWORD_RESET_REQUESTED`, `PASSWORD_RESET`, `LOGIN_SUCCESS`, `LOGIN_FAILED`, dan `MFA_ENROLLED` (tanpa menyimpan password/token mentah!).

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada `invite`, `resend`, `revoke`, `complete`, dan `confirm`.
- **Konkurensi**: partial unique index `WHERE status = 'PENDING'` pada `user_invitation` mencegah undangan ganda paralel; validasi ulang keunikan `username` saat submit secara atomik.
- **Dampak Lock Period**: tidak terblokir oleh `payroll_period`.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms/employee`**: menyediakan aksi **`Invite User`** pada detail karyawan bila belum memiliki `user_account`.
- **`ess`**: menggunakan alur login, lupa/reset password, dan *strong password* yang sama (endpoint/session namespace terpisah `ess`).
- **`notification_outbox`**: memproses pengiriman email `USER_INVITATION` & `PASSWORD_RESET_LINK` secara asinkron (`GEMINI.md` §4.5).

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Panjang minimum password khusus untuk role berprivilese tinggi (mis. `8` umum vs `12` untuk `HR_ADMIN`/`PAYROLL_OFFICER`/`SYSTEM_ADMIN`).
