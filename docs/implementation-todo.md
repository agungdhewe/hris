# Implementation TODO / Checklist — Programmer Agent (HRIS)

> **Acuan Wajib**: [`GEMINI.md`](../GEMINI.md), [`docs/business-rules.md`](business-rules.md), [`docs/hrms/database-schema.md`](hrms/database-schema.md), [`docs/ess/database-schema.md`](ess/database-schema.md), [`docs/enkripsi-data.md`](enkripsi-data.md), dan seluruh file di `docs/{hrms,ess,openapi}/{modules,qa}/`.
>
> **Status Workspace Saat Ini (Sudah Ada)**:
> - [x] Monorepo Gradle Wrapper (`settings.gradle`, `build.gradle`, `gradlew`, `gradlew.bat`, `.gitattributes`, `.gitignore`, `.env.example`)
> - [x] Modul `contracts/`, `hrms/`, `ess/` (scaffold)
> - [x] Flyway `V1` awal: `shared-db/hrms/migrations/V1__init_foundation.sql` & `shared-db/ess/migrations/V1__init_ess.sql` + file seed
> - [x] Kontrak OpenAPI 3.1.0: `contracts/openapi.yaml`

---

## Fase 0 — Fondasi Infrastruktur & Verifikasi Awal (`hrms` & `ess`)

- [x] **0.1 Verifikasi `V1` & `auth-onboarding` gap**:
  - Pastikan `shared-db/hrms/migrations/V1__init_foundation.sql` sudah memuat `user_invitation` & `password_reset_token` (dari [`auth-onboarding.md`](hrms/modules/auth-onboarding.md)) — jika belum, buat migrasi baru **`V2__auth_onboarding.sql`** (*jangan edit `V1` bila sudah pernah dijalankan!*). *(Selesai: dibuat `shared-db/hrms/migrations/V2__auth_onboarding.sql`)*
- [x] **0.2 Jalankan & verifikasi Gradle build**: `./gradlew compileJava test` bersih (Java 25 toolchain).
- [x] **0.3 Koneksi runtime & konfigurasi `.env`**: pastikan PostgreSQL 18, Redis, RustFS, dan Flyway berjalan dari DB kosong tanpa `ddl-auto` (`validate`). *(Terverifikasi: PostgreSQL 18.7, Redis 6379, RustFS 9000 `200`, serta startup `hrms` `V1`–`V3` & `ess` `V1` `/actuator/health` `UP`)*
- [x] **0.4 `TenantContext` & PostgreSQL RLS**: filter/interceptor transaksi wajib mengeksekusi `SET LOCAL app.tenant_id = :tid` (memakai `NULLIF(current_setting('app.tenant_id', true), '')::bigint`).
- [x] **0.5 `CorrelationIdFilter` + Structured JSON Log**: generate/teruskan header `X-Correlation-Id` ke MDC log (`stdout`/`stderr`, tanpa PII/secret) dan kembalikan `correlation_id` pada error `5xx`.
- [x] **0.6 Global Exception Handler**: response error terstruktur (tanpa stack trace / SQL mentah), termasuk `400`/`401`/`403`/`404`/`409`/`429`.
- [x] **0.7 `IdempotencyService`**: dukungan header `Idempotency-Key` (TTL default: 24 jam absensi/pengajuan/approval, 7 hari master/mutasi, 90 hari payroll/webhook).
- [x] **0.8 `AuditLogService` (`audit-versioning`)**: tulis *append-only* ke `audit_log` (`actor_type`, `tenant_id`, `company_id`, masking PII serializer, larang secret/password/token).
- [x] **0.9 `NotificationOutboxService` + ShedLock Worker**: worker asinkron dengan iterasi per `tenant_id` (`SET LOCAL app.tenant_id`), *exponential backoff*, dan *rate limiting* email.
- [x] **0.10 Core Frontend Helper (Hybrid 1-ke-1)**: lengkapi `static/js/core/{template,format,ui}.js` (`fetch()` auto-CSRF & handle `401`, toast **`top-center`**, custom dialog konfirmasi, *busy state* `cursor: wait`, `Ctrl+S`/`Cmd+S`, `Esc` *Modal Stack*, *searchable combobox*, perataan grid: status/checkbox/integer rata tengah, uang rata kanan tanpa simbol mata uang).

---

## Fase 1 — `hrms` Gelombang 1: Auth, Master & Karyawan (`Prioritas 1`)

- [x] **1.1 Autentikasi & Onboarding User (`auth-onboarding`)**:
  - [x] Login stateful Redis session (`HttpOnly` + `Secure` + `SameSite`), Argon2id, rate limit/lockout login, dan index `user_sessions:{tenantId}:{userId}` untuk *instant revocation* lintas `hrms`/`ess`.
  - [x] Pre-login lookup (`tenant_code`/subdomain atau fungsi `SECURITY DEFINER` terbatas).
  - [x] MFA wajib untuk `HR_ADMIN`, `PAYROLL_OFFICER`, `SYSTEM_ADMIN` (`P-02`).
  - [x] `PasswordPolicyValidator` (min. 8, huruf kecil+besar+angka+simbol, tanpa spasi) + checklist real-time di frontend.
  - [x] Invite User (dari detail `employee` maupun non-karyawan `person_id = NULL`), Resend, Revoke, halaman `/onboarding`, `/forgot-password` (pesan netral anti-enumerasi, tanpa *masked email*), dan `/reset-password` (TTL 15–30 mnt, cabut semua session Redis).
  - [x] Unit/integration test sesuai [`auth-onboarding-test.md`](hrms/qa/auth-onboarding-test.md).
- [x] **1.2 `master-policy`**:
  - [x] CRUD `company`, `site` (`is_head_office` atomik, `timezone` IANA, `site_umk_history`), `tax_office` (`nitku`/`npwp_branch`), `org_unit`, `job_position`, `pay_group`, `holiday_calendar`, `module_toggle`, `policy_setting` (fallback hierarkis), `disciplinary_level_policy`, `exit_clearance_template`, `announcement`.
  - [x] Enforcement backend `module_toggle` + UI adaptif (sembunyikan picker bila hanya 1 `company`/`site`).
  - [x] Frontend 1-ke-1 (`views/menus/*.html` + `js/menus/*.js`) & test sesuai [`master-policy-test.md`](hrms/qa/master-policy-test.md).
- [x] **1.3 `employee`**:
  - [x] Service & UI 3 lapis (`person` → `employment` → `assignment`, `user_account` terpisah, `employment_bank_account`, `person_emergency_contact`).
  - [x] Mode ***Payroll Only*** (`assignment` nullable) & alur ***Rehire*** (*reuse* `person`).
  - [x] Enkripsi kolom PII runtime (`FieldCryptoService` AES-256-GCM + `key_version` + `blind_index` HMAC `tenant_id:field_name:normalized` + `pg_advisory_xact_lock` saat rotasi `blind_index` + *crypto self-test in-memory* saat startup).
  - [x] Upload/download dokumen **RustFS** (`person_document`, UUID object key, batas 2/5 MB, *magic bytes*, *streaming proxy* ber-header `nosniff`/`CSP: default-src 'none'; sandbox`/`attachment`, abstraksi ClamAV `PENDING_SCAN → CLEAN / INFECTED`, cleanup job *orphan* >24 jam).
  - [x] **Seeder foto sample (`dev` only)**: muat `shared-db/pic/<employee_id>.jpg` (`1.jpg`–`153.jpg`) ke bucket privat **RustFS** (object key UUID + prefix `tenant_id`, `doc_category = 'PROFILE_PHOTO'`, `scan_status = 'CLEAN'`, pakai `Path.of(...)`) — jangan serve langsung dari filesystem di produksi.
  - [x] Fitur ***unmask* PII** & *bulk export* CSV/Excel wajib tercatat di `audit_log`.
  - [x] Scoping RBAC tegas `employer_company_id` vs `work_company_id` (`CLIENT_SUPERVISOR`).
  - [x] Test sesuai [`employee-test.md`](hrms/qa/employee-test.md).
- [x] **1.4 `audit-versioning`**:
  - [x] Grid & detail `audit_log` *read-only* (whitelist `ORDER BY`, filter tanggal/aktor/`action`/`correlation_id`, paginasi wajib, self-audit saat export).
  - [x] Verifikasi DB user runtime hanya `INSERT`/`SELECT` + trigger penolak `UPDATE`/`DELETE`.
  - [x] Test sesuai [`audit-versioning-test.md`](hrms/qa/audit-versioning-test.md) & [`security-crosscutting-test.md`](hrms/qa/security-crosscutting-test.md).

---

## Fase 2 — `hrms` Gelombang 2: Operasional Harian

- [x] **2.1 Migrasi Flyway**: buat `shared-db/hrms/migrations/V*__wave2_shift_attendance_leave.sql` (tanpa FK `payroll_period_id` dulu — *deferred FK* di gelombang 4). *(Selesai: `V4__wave2_shift_attendance_leave.sql`)*
- [x] **2.2 `shift`**: master `shift` (`is_cross_day`, `is_irregular`, `scheduled_break_*`), `shift_pattern`, `shift_assignment` anti-overlap, import CSV/XLSX (*staging preview + atomic commit*).
- [x] **2.3 `attendance`**: `attendance_log` (`smart default IN/OUT + explicit override`, `max open session` `MISSING_OUT`, `external_device_id`, `ip_address`, `user_agent`, `server_received_at`), Geofencing (`SINGLE_SITE`/`MULTI_SITE`/`FREE` + heuristik Fake GPS + opsi *live selfie*), **QR Kiosk Display** (token HMAC rotasi 10–30 dtk), `break_log` (`NONE`/`LOG_ONLY`/`DEDUCT_EXCESS`/`DEDUCT_ACTUAL`), `attendance_summary`, `attendance_correction_request`, dan **`overtime_entry`** satu pintu (`WORKFLOW`/`UPLOAD`/`MANUAL` + anti-duplikasi konflik `HYBRID`).
- [x] **2.4 `leave`**: `leave_type` dinamis (4 kategori perilaku), `leave_balance` (`NUMERIC(5,2)`, `min_balance_allowed`, `SELECT ... FOR UPDATE`), `leave_balance_ledger`, `leave_request` (matriks `P-04`, cuti ½ hari, *advance leave*), `leave_cancellation_request`, `approval_step` (1–3 level, `REQUEST_REVISION`→`NEED_REVISION` expiry, `BACKDATE`, Reminder→Eskalasi `OVERDUE`), `approval_delegation` (non-transitif).
- [x] **2.5 Job ShedLock (per jam, evaluasi `site.timezone`)**: SLA reminder/eskalasi, `EXPIRED` `NEED_REVISION`, *accrual* & *carry-forward*.
- [x] **2.6 Test Gelombang 2**: [`shift-test.md`](hrms/qa/shift-test.md), [`attendance-test.md`](hrms/qa/attendance-test.md), [`leave-test.md`](hrms/qa/leave-test.md).

---

## Fase 3 — `hrms` Gelombang 3: Siklus Hidup Karyawan

- [x] **3.1 Migrasi Flyway**: buat `shared-db/hrms/migrations/V*__wave3_lifecycle.sql`.
- [x] **3.2 `onboarding`**, **`career`**, **`mutation`** (termasuk pengalihan antrian `PENDING` `P-09`, `CROSS_COMPANY`, & *split* klien *outsourcing*), **`disciplinary`** (skema dinamis `P-10`, `EXPIRED`/`REVOKED`), **`exit-clearance`** (`HARD_BLOCK`, `override`, `WAIVED`, *withdraw resign*, cabut akses `ess` & alihkan approval).
- [x] **3.3 Job ShedLock (per jam, per `site.timezone`)**: penerapan `SCHEDULED` `career`/`mutation`, SP `EXPIRED`, pencabutan akses akhir `last_working_day`.
- [x] **3.4 Test Gelombang 3**: `onboarding-test.md`, `career-test.md`, `mutation-test.md`, `disciplinary-test.md`, `exit-clearance-test.md`.

---

## Fase 4 — `hrms` Gelombang 4: Kompensasi & Payroll

- [x] **4.1 Migrasi Flyway**: buat `shared-db/hrms/migrations/V*__wave4_payroll_tax.sql` + `ALTER TABLE` *deferred FK* `payroll_period_id` pada `attendance_summary` & `overtime_entry`.
- [x] **4.2 `compensation-benefit`**: `payroll_component` dinamis (`tax_deduction_type`, `half_day_leave_rule`, `priority_order`), `compensation_assignment` effective-dated, import variabel *Payroll Only* (*atomic*).
- [x] **4.3 Isolated Tax Engine (`hris.hrms.payroll.tax`)**: implementasikan `Pph21TaxCalculator` terpisah (TER Jan–Nov dengan agregasi bruto bulanan, Pasal 17 Des/masa terakhir, `GROSS`/`NETT`/`GROSS_UP`/`MIX`, kategori pegawai khusus, tabel tarif DB ber-`effective_date` tanpa *hardcode*) + unit test ekstensif.
- [x] **4.4 `payroll`**: `payroll_period` (`period_seq` untuk `WEEKLY`/`BIWEEKLY`), `payroll_run` (`REGULAR`/`OFF_CYCLE`), `payroll_run_employee`, `payroll_run_snapshot` (`site_id` nullable *Payroll Only*, `tax_office_id NOT NULL` fallback Kantor Pusat), `payroll_line`, `payroll_adjustment` (rapel), lock `FOR SHARE`/`FOR UPDATE` (`C-04`), `REOPEN` *configurable* (`P-08`), `HARD_BLOCK` exit clearance (`P-11`), rilis slip `PUBLISH` / terjadwal (`P-16`), dan export batch PDF privat di RustFS.
- [x] **4.5 Test Gelombang 4**: [`compensation-benefit-test.md`](hrms/qa/compensation-benefit-test.md) & [`payroll-test.md`](hrms/qa/payroll-test.md).

---

## Fase 5 — `ess` Mobile-First Web App (`Prioritas 2`)

- [ ] **5.1 Fondasi `ess`**: auth Redis session (namespace terpisah `ess`), klien HTTP internal **`ess → hrms`** (mTLS / signed short-lived internal JWT 30–60 dtk + `X-Correlation-Id`), validasi kepemilikan & status `employment_id`, *company/employment switcher* (`ess_user_preference`), serta layout mobile-first (`< 768px`, target sentuh `44×44 px`).
- [ ] **5.2 Implementasi 9 Modul `ess`**: `leave-permission`, `overtime`, `approval`, `approval-delegation`, `exit-clearance-signoff`, `attendance`, `leave-balance-summary`, `payslip` (mode *read-only* 90 hari pasca exit), dan `notification-announcement` (`ess_notification_read_state`).
- [ ] **5.3 Test `ess`**: seluruh 9 file di `docs/ess/qa/*-test.md`.

---

## Fase 6 — `openapi` Gateway (`Prioritas 3 — Fase Berikutnya`)

- [ ] Scaffold modul `openapi` (`hris.openapi`, tanpa dependensi dari `hrms`/`ess` ke `openapi`).
- [ ] Implementasikan 3 endpoint sesuai [`contracts/openapi.yaml`](../contracts/openapi.yaml) (wajib `company_code`, `OAuth2 Client Credentials` + IP Allowlist *configurable*, rate limiting Redis, `Idempotency-Key`, REST internal `openapi → hrms`), plus standar webhook `HMAC-SHA256` & outbox `DEAD_LETTER`.
- [ ] Test sesuai `docs/openapi/qa/*-test.md`.
