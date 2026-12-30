# Final Critical Review Blueprint HRIS (Pra-Implementasi Flyway & Gradle)

- **Tanggal Audit**: 2026-12-30
- **Perspektif Audit**: Principal System Architect, HRIS/Payroll Specialist, Application Security Lead, & QA Lead
- **Cakupan File Diaudit (61 file, 100% dibaca)**:
  - Dokumen Inti: [`GEMINI.md`](../GEMINI.md), [`README.md`](../README.md), [`docs/business-rules.md`](business-rules.md), [`docs/pending-decisions.md`](pending-decisions.md), [`docs/enkripsi-data.md`](enkripsi-data.md)
  - Desain DB & Handoff Flyway: [`docs/hrms/database-schema.md`](hrms/database-schema.md), [`docs/ess/database-schema.md`](ess/database-schema.md), [`shared-db/flyway-handoff-hris.md`](../shared-db/flyway-handoff-hris.md), [`shared-db/flyway-handoff-ess.md`](../shared-db/flyway-handoff-ess.md)
  - Kontrak Eksternal: [`contracts/openapi.yaml`](../contracts/openapi.yaml)
  - Spesifikasi & QA Modul: `docs/hrms/{modules,qa}/*` (13 modul + 13 QA), `docs/ess/{modules,qa}/*` (9 modul + 9 QA), `docs/openapi/{modules,qa}/*` (4 modul + 4 QA)
- **Verdict Akhir**: **CONDITIONAL GO** *(lihat Bagian 6 untuk syarat mutlak pra-`V1` & pra-scaffold Gradle)*

> **Catatan**: Tidak ada dokumen sumber yang diubah. Seluruh usulan perbaikan ditandai eksplisit sebagai **`[Saran]`**.

---

## Ringkasan Eksekutif

Blueprint HRIS ini telah mengalami peningkatan kematangan yang signifikan dibanding tahap awal: seluruh 23 keputusan inti (`P-01` s.d. `P-23`) telah terintegrasi ke 26 spesifikasi modul dan 26 dokumen QA, pemisahan `hrms`/`ess`/`openapi` sangat disiplin, serta pola *defense-in-depth* (RLS, enkripsi kolom + `blind_index` ber-`tenant_id`, *streaming proxy* RustFS, isolasi `hris.hrms.payroll.tax`, `payroll_period` vs `payroll_run`, dan `site`/`tax_office` snapshot) sudah berada di standar produksi.

Meski demikian, audit silang antar-61 file masih menemukan **5 temuan `CRITICAL`**, **6 temuan `HIGH`**, **5 temuan `MEDIUM`**, dan **3 temuan `LOW`** yang **akan langsung menyebabkan kegagalan eksekusi Flyway di PostgreSQL 18, rusaknya login/worker ShedLock karena RLS, putusnya skenario `CLIENT_SUPERVISOR` (outsourcing), atau inkonsistensi skema bila tidak diperbaiki sebelum menulis `V1__init_foundation.sql`**.

| Kategori Risiko | Jumlah Temuan | Ringkasan Dampak Utama |
| :--- | :---: | :--- |
| **CRITICAL** | 5 | Kegagalan runtime RLS pada login & ShedLock worker, FK `employment` mematahkan `CLIENT_SUPERVISOR`, tabel `org_unit`/`job_position` hilang, syntax error DDL PostgreSQL 18 & rusaknya `WEEKLY`/`BIWEEKLY`, ketidakselarasan `attendance_log` vs `openapi.yaml`. |
| **HIGH** | 6 | Kolom & tabel wajib modul (`announcement`, `payroll_run_employee`, `mutation_effect`/`bonus_effect`, dll.) hilang dari `database-schema.md`, FK lintas gelombang `V2→V4` & status RLS tabel pajak global, fallback `Payroll Only` pada `payroll_run_snapshot` + `EXCLUDE USING GIST`, stale docs, celah keamanan `ess`/rotasi `blind_index`/`audit_log.actor_type`, serta versi eksak Spring Boot (Java 25) masih `[TBD]`. |
| **MEDIUM** | 5 | Kolom JSONB tanpa FK integritas, kolom workflow yang hilang di `overtime_entry` & pembatalan cuti `APPROVED`, indeks/unique minor `exit_case`/`template`, celah traceability QA `BR-*`, dan jadwal job harian lintas zona waktu. |
| **LOW** | 3 | Salah rujukan `Rule Ref` di 2 file QA, standardisasi kolom metadata audit (`created_at`/`updated_at`) di handoff Flyway, dan catatan persiapan skema `openapi` fase 3. |

---

## 1. Temuan CRITICAL (Wajib Diperbaiki Sebelum Flyway `V1` & Scaffold Gradle)

### `F-CRIT-01` — `FORCE ROW LEVEL SECURITY` Memblokir Pre-Login Lookup & Seluruh Multi-Tenant Background Workers (ShedLock)
- **File & Referensi**:
  - `shared-db/flyway-handoff-hris.md` (§2 #4)
  - `shared-db/flyway-handoff-ess.md` (§2 #4)
  - `docs/hrms/database-schema.md` (Konvensi #3, §2.2 `user_account`, §2.3 `notification_outbox`, `idempotency_key`)
  - `GEMINI.md` (§3.1, §4.4, §4.5)
- **Masalah Inti**:
  1. Ekspresi RLS `current_setting('app.tenant_id', true)::bigint` akan **melempar error runtime PostgreSQL** (`invalid input syntax for type bigint: ""`) bila `app.tenant_id` di-reset menjadi string kosong (`''`) di connection pool (HikariCP) alih-alih `NULL`.
  2. Mengaktifkan `FORCE ROW LEVEL SECURITY` pada `user_account` akan membuat query **login** (sebelum `tenant_id` diketahui, jika login tidak mewajibkan `tenant_code`/subdomain) mengembalikan **0 baris**.
  3. Seluruh *scheduled job* multi-tenant ber-ShedLock (`notification_outbox` worker, cleanup `idempotency_key`, cleanup *orphan* `person_document` >24 jam, kedaluwarsa SP `EXPIRED`, reminder/eskalasi SLA `OVERDUE`, `EXPIRED` `NEED_REVISION`, penerapan `effective_date` `career`/`mutation`, pencabutan akses pasca exit, dan `scheduled_publish_at` slip gaji) berjalan memakai DB user runtime `hrms`. Dengan `FORCE ROW LEVEL SECURITY`, query lintas tenant tanpa `SET LOCAL app.tenant_id` akan **diam-diam mengembalikan 0 baris** sehingga seluruh otomasi sistem mati!
- **Usulan Perbaikan `[Saran]`**:
  - Wajib gunakan ekspresi aman **`NULLIF(current_setting('app.tenant_id', true), '')::bigint`** pada seluruh RLS policy di `hrms` & `ess`.
  - Tetapkan pola resmi di `GEMINI.md` & `flyway-handoff-hris.md`: (a) semua *scheduled job* ShedLock wajib melakukan iterasi `SELECT id FROM hrms.tenant WHERE is_active = true`, lalu membuka transaksi terpisah per `tenant` dengan `SET LOCAL app.tenant_id = :tid` (RLS tetap aktif 100%, tidak perlu `BYPASSRLS` untuk user runtime!); (b) untuk pre-login lookup `user_account`, wajibkan input/subdomain `tenant_code` pada `/login` **atau** sediakan fungsi PostgreSQL `SECURITY DEFINER` terbatas hanya mengembalikan `(tenant_id, user_account_id)` berdasarkan `username`/`email`.

### `F-CRIT-02` — FK ke `employment` Mematahkan Skenario Outsourcing (`CLIENT_SUPERVISOR`) & Approver/Eskalasi Non-Karyawan
- **File & Referensi**:
  - `docs/hrms/database-schema.md` (§2.2 `assignment.manager_employment_id`, §3 `approval_step`, `approval_delegation.delegator_employment_id`/`delegate_employment_id`)
  - `docs/hrms/modules/employee.md` (`BR-EMP-05`, `TC-EMP-P04`)
  - `docs/hrms/modules/leave.md` (§2, `BR-LV-07`)
  - `docs/hrms/modules/exit-clearance.md` (§2)
  - `docs/ess/modules/approval.md` (§2), `approval-delegation.md` (§2)
- **Masalah Inti**:
  - `employee.md` (`BR-EMP-05`) secara tegas menetapkan bahwa `CLIENT_SUPERVISOR`, konsultan payroll, dan `HR_ADMIN` tertentu memiliki **`user_account` tanpa baris `person`/`employment`**.
  - Namun di `docs/hrms/database-schema.md`, atasan langsung pada `assignment` hanya bertipe `manager_employment_id` (FK ke `employment`), delegasi pada `approval_delegation` hanya bertipe `delegator_employment_id`/`delegate_employment_id` (FK ke `employment`), dan `approval_step` (`assigned_approver_id`, `acted_by_id`, `delegated_from_id`, `escalated_from_id`) tidak menegaskan apakah target FK-nya `user_account` atau `employment`.
  - Akibatnya, **`CLIENT_SUPERVISOR` mustahil ditunjuk sebagai atasan pada `assignment`**, mustahil menerima routing approval operasional harian di `ess/approval`, dan mustahil membuat/menerima delegasi approval; begitu juga `HR_ADMIN` non-karyawan tidak bisa menjadi penerima eskalasi `OVERDUE`!
- **Usulan Perbaikan `[Saran]`**:
  - Ganti seluruh kolom identitas aktor workflow/otorisasi agar merujuk ke **`user_account(id)`**:
    - `assignment`: gunakan `manager_user_account_id BIGINT FK NULL` (boleh tetap mendampingi atau menggantikan `manager_employment_id`).
    - `approval_step`: ubah menjadi `assigned_approver_user_id`, `acted_by_user_id`, `delegated_from_user_id`, `escalated_from_user_id` (semua FK ke `user_account(id)`).
    - `approval_delegation`: ubah menjadi `delegator_user_id` dan `delegate_user_id` (FK ke `user_account(id)`). Validasi larangan delegasi ke karyawan non-aktif/exit dicek melalui `user_account.status = 'ACTIVE'` + status `employment` tertaut (jika ada).

### `F-CRIT-03` — Tabel Master `org_unit` (`unit`) & `job_position` (`position`) Hilang Sepenuhnya dari Skema DB & Handoff Flyway
- **File & Referensi**:
  - `docs/hrms/database-schema.md` (§2.2 `assignment`, `role_assignment`; §4 `career_history`, `mutation_request`)
  - `shared-db/flyway-handoff-hris.md` (§1)
  - `GEMINI.md` (§2.2 Master Bervolume Besar: `Unit`, `Position`)
- **Masalah Inti**:
  - `assignment` (Gelombang 1) mencantumkan `unit_id BIGINT NULL *(FK menyusul)*` dan `position_id BIGINT NULL *(FK menyusul)*`; `career_history` dan `mutation_request` (Gelombang 3) memakai `from_position_id`, `to_position_id`, `to_unit_id`; `role_assignment` memiliki `scope_type = 'UNIT'` (namun **tanpa kolom `scope_unit_id`**!).
  - **Tidak ada satu pun definisi tabel `org_unit`/`unit` maupun `job_position`/`position`** di Gelombang 1, 2, 3, maupun 4 pada `database-schema.md` dan `flyway-handoff-hris.md`. Referensi `unit_id`/`position_id` akan menggantung tanpa integritas referensial dan menu master organisasi/jabatan tidak memiliki tabel.
- **Usulan Perbaikan `[Saran]`**:
  - Tambahkan 2 tabel ke **Gelombang 1 (`V1__init_foundation.sql`)** sebelum `role_assignment` dan `assignment`:
    - **`org_unit`**: `id` BIGINT PK, `tenant_id` FK, `company_id` FK, `parent_unit_id` BIGINT FK NULL, `unit_code` VARCHAR(50), `name` VARCHAR(150), `is_active` BOOLEAN, `version` INT (`UNIQUE (company_id, unit_code)`, RLS `tenant_id`, delete `NON_AKTIF`).
    - **`job_position`**: `id` BIGINT PK, `tenant_id` FK, `company_id` FK, `position_code` VARCHAR(50), `name` VARCHAR(150), `grade_code` VARCHAR(30) NULL, `is_active` BOOLEAN, `version` INT (`UNIQUE (company_id, position_code)`, RLS `tenant_id`, delete `NON_AKTIF`).
  - Tambahkan **`scope_unit_id BIGINT FK NULL`** (referensi `org_unit(id)`) pada `role_assignment` dan pasang FK langsung `unit_id`/`position_id` pada `assignment` sejak `V1`!

### `F-CRIT-04` — 3 Jebakan DDL PostgreSQL 18: Syntax Error `UNIQUE (COALESCE(...))`, `payroll_period` Mematahkan `WEEKLY`/`BIWEEKLY`, & Cross-Table `CHECK` di `leave_balance`
- **File & Referensi**:
  - `docs/hrms/database-schema.md` (§2.1 `module_toggle`, `holiday_calendar`, `disciplinary_level_policy`; §3 `shift`, `attendance_summary`, `leave_type`, `leave_balance`; §5 `payroll_component`, `payroll_period`)
  - `docs/hrms/modules/leave.md` (`BR-LV-02`, `BR-LV-03`)
  - `docs/pending-decisions.md` (`P-13`)
- **Masalah Inti**:
  1. **Syntax Error `UNIQUE (... COALESCE(...))`**: Sebanyak **7 tabel** menuliskan ekspresi `COALESCE(company_id, 0)` di dalam `UNIQUE (...)`. Di PostgreSQL 18, ekspresi/fungsi **tidak valid di dalam `UNIQUE` table constraint** — hanya boleh di `CREATE UNIQUE INDEX` atau memakai syntax native PostgreSQL 15+/18 **`UNIQUE NULLS NOT DISTINCT`** (lebih aman karena tidak memakai angka ajaib `0`).
  2. **`payroll_period` Mematahkan `WEEKLY`/`BIWEEKLY`**: `pay_group.frequency` mendukung `MONTHLY`/`BIWEEKLY`/`WEEKLY` (`P-13`), tetapi `payroll_period` memakai `UNIQUE (company_id, pay_group_id, period_year, period_month)`. Frekuensi mingguan (4–5 periode/bulan) atau 2-mingguan (2–3 periode/bulan) akan **gagal insert pada periode ke-2 di bulan yang sama**.
  3. **Cross-Table `CHECK` Constraint Mustahil di `leave_balance`**: `leave.md` `BR-LV-02`/`BR-LV-03` mewajibkan DB `CHECK` constraint berdasarkan `leave_type.allow_negative_balance` & `max_negative_days`. Di PostgreSQL, `CHECK` constraint tidak dapat merujuk tabel lain (`leave_type`).
- **Usulan Perbaikan `[Saran]`**:
  - Ubah 7 definisi unique dengan kolom nullable menjadi **`UNIQUE NULLS NOT DISTINCT (...)`** (atau `CREATE UNIQUE INDEX ... NULLS NOT DISTINCT ... WHERE deleted_at IS NULL` untuk entitas `SOFT_DELETE` seperti `holiday_calendar`).
  - Tambahkan kolom **`period_seq SMALLINT NOT NULL DEFAULT 1`** (dan `period_code VARCHAR(30) NOT NULL`) pada `payroll_period`, lalu ubah constraint menjadi `UNIQUE (company_id, pay_group_id, period_year, period_month, period_seq)`.
  - Tambahkan kolom **`min_balance_allowed NUMERIC(5,2) NOT NULL DEFAULT 0`** pada `leave_balance` (disinkronkan dari `leave_type`: `0` bila `allow_negative_balance = false`, atau `-max_negative_days` bila `true`) sehingga `CHECK (entitled + carried_forward - used - reserved >= min_balance_allowed)` valid di PostgreSQL 18.

### `F-CRIT-05` — Inkonsistensi `attendance_log` vs `contracts/openapi.yaml` & `attendance.md`, serta `nullable: true` Tidak Valid di OpenAPI 3.1.0
- **File & Referensi**:
  - `docs/hrms/database-schema.md` (§3 `attendance_log`)
  - `contracts/openapi.yaml` (baris 1, 232–255, 296, 301, 326)
  - `docs/hrms/modules/attendance.md` (`BR-ATT-02`, §4)
  - `docs/openapi/modules/integration-gateway.md` (`BR-IGW-01`)
- **Masalah Inti**:
  1. `contracts/openapi.yaml` (`ExternalAttendanceLogRequest`) mengirim `device_id`, `verification_method` (`FINGERPRINT`/`FACE`/`CARD`/`PIN`/`OTHER`), dan `direction` (`IN`/`OUT`/`BREAK_OUT`/`BREAK_IN`, opsional). Namun `attendance_log` di `database-schema.md` **tidak memiliki kolom `device_id` dan `verification_method`**, `direction` hanya `IN`/`OUT`, dan `method` hanya `GEOFENCE`/`QR`/`IMPORT`/`MANUAL` (tidak ada `EXTERNAL_DEVICE`).
  2. `attendance.md` `BR-ATT-02` mewajibkan pencatatan `ip_address`, `user_agent`, dan `server_received_at` (UTC) pada `attendance_log` untuk mitigasi Fake GPS (*timestamp drift*), tetapi **ketiga kolom tersebut hilang** di `database-schema.md`.
  3. `contracts/openapi.yaml` mendeklarasikan **`openapi: 3.1.0`**, namun menggunakan kata kunci **`nullable: true`** (baris 296, 301, 326) yang **dihapus di OpenAPI 3.1.0** — memicu kegagalan validator/generator OpenAPI 3.1.
  4. Pada skenario *outsourcing*, belum ditegaskan di `openapi.yaml` apakah `company_code` pada `/attendance/employees` dicocokkan terhadap `work_company_id` (klien) atau `employer_company_id`, dan pada `/employees/resigned` terhadap `employer_company_id` atau `work_company_id`.
- **Usulan Perbaikan `[Saran]`**:
  - Lengkapi `attendance_log` di `database-schema.md`: tambahkan `external_device_id VARCHAR(100) NULL`, `verification_method VARCHAR(30) NULL`, `ip_address INET NULL`, `user_agent TEXT NULL`, `server_received_at TIMESTAMPTZ NOT NULL DEFAULT now()`, perluas `method` menjadi `('GEOFENCE','QR','IMPORT','MANUAL','EXTERNAL_DEVICE')`, dan dokumentasikan pemetaan `BREAK_OUT`/`BREAK_IN` dari mesin eksternal ke `break_log`.
  - Perbaiki `contracts/openapi.yaml`: ubah `nullable: true` menjadi `type: ["string", "null"]` (sesuai OpenAPI 3.1 / JSON Schema 2020-12) **atau** gunakan `openapi: 3.0.3` bila toolchain Spring/Java yang dipilih menargetkan 3.0.
  - Tegaskan di `openapi.yaml` & `integration-gateway.md` aturan resolusi `company_code` untuk *outsourcing* (mis. `/attendance/employees` mencocokkan `work_company_id` bila tipe `CLIENT` dan `employer_company_id` bila `INTERNAL`; `/employees/resigned` mencocokkan `employer_company_id` serta mendukung akses klien atas berakhirnya penempatan di `work_company_id`).

---

## 2. Temuan HIGH (Wajib Diselesaikan Sebelum / Bersamaan dengan Gelombang Terkait)

### `F-HIGH-01` — Kolom & Tabel Wajib Modul Hilang dari `docs/hrms/database-schema.md`
- **File & Referensi**:
  - `docs/hrms/database-schema.md` (§2.1, §3, §4, §5)
  - `docs/hrms/modules/disciplinary.md` (`BR-DSC-01`), `mutation.md` (`BR-MUT-07`), `compensation-benefit.md` (§1), `leave.md` (`BR-LV-01`, `BR-LV-03`), `exit-clearance.md` (§4), `payroll.md` (`BR-PR-03`, `P-22`), `docs/ess/modules/notification-announcement.md` (`BR-ENA-03`)
- **Masalah Inti**: Terdapat 7 ketidaksinkronan antara spesifikasi modul dan `database-schema.md`:
  1. **`disciplinary_level_policy`** kehilangan kolom **`mutation_effect`** dan **`bonus_effect`** (hanya punya `promotion_effect` & `salary_effect`, padahal `BR-DSC-01`, `BR-MUT-07`, dan `TC-MUT-N03` membutuhkannya).
  2. **`payroll_component`** kehilangan kolom dampak cuti ½ hari (mis. **`half_day_leave_rule`** — disyaratkan `compensation-benefit.md` §1 & `H-02`) dan kolom pengurang bruto Pasal 17 (mis. **`tax_deduction_type`**: `NONE`/`PENSION`/`ZAKAT` — disyaratkan `P-22`).
  3. **`leave_type`** kehilangan **`require_attachment_after_days SMALLINT NULL`** dan **`require_advance_extra_approval BOOLEAN NOT NULL DEFAULT false`** (`BR-LV-01`, `BR-LV-03`).
  4. **`exit_case`** kehilangan **`exit_doc_id BIGINT FK NULL`** (surat resign/terminasi di `exit-clearance.md` §4), dan `exit_clearance_item` tidak mencantumkan `updated_by`/`updated_at` di `database-schema.md`.
  5. **Tabel `announcement` hilang total**: `ess/notification-announcement.md` (`BR-ENA-03`, `TC-ENA-P03`, `TC-ENA-N01`, `TC-ENA-R01`) memerlukan pengumuman perusahaan ber-target `company_id`/`site_id`/`unit_id` (dan tersembunyi bagi alumni *read-only*), tetapi `database-schema.md` hanya memiliki `notification_outbox` (queue event/email, bukan entitas pengumuman!).
  6. **Tabel `payroll_run_employee` hilang**: `payroll_run` hanya menyimpan agregat perusahaan, sedangkan `payroll_line` menyimpan baris per komponen. Tanpa tabel header per `(payroll_run_id, employment_id)` (`gross_pay`, `taxable_gross`, `pph21_amount`, `bpjs_employee_total`, `total_deduction`, `net_pay`, `is_final_payroll`, `exit_override_used`), agregasi bruto & PPh 21 Jan–Nov (`P-22`), pemeriksaan THP negatif (`C-05`), dan performa tampilan slip 5.000 karyawan akan terganggu.
  7. **`shift`** kehilangan kolom waktu default istirahat (`scheduled_break_start`, `scheduled_break_end`) yang divalidasi oleh `shift.md` `BR-SHF-04`.
- **Usulan Perbaikan `[Saran]`**: Perbarui `docs/hrms/database-schema.md` dengan seluruh kolom yang hilang di atas, tambahkan tabel **`announcement`** (Gelombang 1 atau 2, dengan `company_id`/`site_id`/`unit_id` target & `published_at`/`expires_at`) dan **`payroll_run_employee`** (Gelombang 4) sebelum agen Flyway membuat `V1`–`V4`.

### `F-HIGH-02` — FK Lintas Gelombang (`V2 → V4`), Ambiguitas RLS Tabel Pajak Global, & PK Partisi `audit_log`
- **File & Referensi**:
  - `docs/hrms/database-schema.md` (Konvensi #3, §2.3 `audit_log`, §3 `attendance_summary` & `overtime_entry`, §5 `tax_*` & `bpjs_rate_cap`)
  - `shared-db/flyway-handoff-hris.md` (§1, §2 #4)
  - `docs/hrms/modules/audit-versioning.md` (§4)
- **Masalah Inti**:
  1. `attendance_summary` dan `overtime_entry` di **`V2`** memiliki kolom `payroll_period_id BIGINT NULL`, sedangkan `payroll_period` baru dibuat di **`V4`**. Handoff belum menginstruksikan secara eksplisit bahwa `V2` tidak boleh membuat FK ke `payroll_period` dan **`V4` wajib menjalankan `ALTER TABLE ... ADD CONSTRAINT`** untuk mengikat FK tersebut.
  2. Tabel `tax_ter_rate`, `tax_ptkp`, `tax_article17_bracket`, dan `bpjs_rate_cap` disebut *"tabel referensi global"*, tetapi `flyway-handoff-hris.md` §2 #4 belum mengecualikannya secara eksplisit dari kewajiban `tenant_id` & RLS (berpotensi menimbulkan kebingungan apakah tabel pajak per-tenant atau global).
  3. `audit-versioning.md` §4 menyatakan `audit_log` siap partisi bulanan/tahunan, tetapi `database-schema.md` mendefinisikan `event_id BIGINT PK` tunggal. Di PostgreSQL 18, tabel terpartisi menurut `occurred_at` **mewajibkan kolom kunci partisi ada di Primary Key**: `PRIMARY KEY (event_id, occurred_at)`.
- **Usulan Perbaikan `[Saran]`**:
  - Tambahkan catatan eksplisit di `flyway-handoff-hris.md` tentang *deferred FK* `V2 → V4` (`ALTER TABLE` di `V4`).
  - Daftarkan secara eksplisit tabel **non-tenant (tanpa `tenant_id` & tanpa RLS)**: `tenant`, `shedlock`, `tax_ter_rate`, `tax_ptkp`, `tax_article17_bracket`, `bpjs_rate_cap`.
  - Tetapkan sejak `V1` apakah `audit_log` langsung dibuat `PARTITION BY RANGE (occurred_at)` dengan `PRIMARY KEY (event_id, occurred_at)` (atau cukup tabel reguler dengan `PRIMARY KEY (event_id, occurred_at)` bila migrasi partisi direncanakan kemudian).

### `F-HIGH-03` — Celah `payroll_run_snapshot` pada Mode *Payroll Only* & Ekstensi `btree_gist` / `EXCLUDE USING GIST` pada `assignment`
- **File & Referensi**:
  - `docs/hrms/database-schema.md` (§2.2 `assignment`, §5 `payroll_run_snapshot`)
  - `shared-db/flyway-handoff-hris.md` (§2 #8)
  - `docs/hrms/modules/employee.md` (`BR-EMP-03`), `payroll.md` (`BR-PR-04`)
- **Masalah Inti**:
  1. Pada mode ***Payroll Only*** (`BR-EMP-03`), `assignment.site_id` boleh **`NULL`** (bahkan karyawan bisa tanpa baris `assignment`). Namun `payroll_run_snapshot` tidak menjelaskan perilaku bila `assignment.site_id IS NULL` — apakah `site_id` boleh `NULL` dan `tax_office_id` wajib *fallback* ke Kantor Pusat `employer_company_id`?
  2. Pada `assignment`, `EXCLUDE USING GIST` mensyaratkan ekstensi **`btree_gist`** (`CREATE EXTENSION btree_gist`), yang sering **ditolak oleh PostgreSQL** jika dieksekusi oleh DB user Flyway non-superuser. Selain itu, definisi rentang tanggal pada constraint wajib ditulis persis `daterange(valid_from, valid_to, '[]')` dengan filter `WHERE (is_primary = true AND status <> 'ENDED')` (atau memastikan mutasi memperbarui `valid_to = effective_date - 1` sebelum insert baris baru dalam 1 transaksi).
- **Usulan Perbaikan `[Saran]`**:
  - Tegaskan di `payroll.md` & `database-schema.md`: jika `assignment.site_id IS NULL` (mode *Payroll Only*), `payroll_run_snapshot.site_id` dapat `NULL` atau fallback ke `site` Kantor Pusat, sementara **`tax_office_id` wajib `NOT NULL`** (fallback ke `tax_office` Kantor Pusat `employer_company_id`).
  - Pisahkan `CREATE EXTENSION IF NOT EXISTS btree_gist;` ke script *bootstrap* DBA sebelum Flyway `hrms` berjalan, dan tuliskan bentuk exact `EXCLUDE USING GIST (employment_id WITH =, daterange(valid_from, valid_to, '[]') WITH &&) WHERE (is_primary = true)` di `flyway-handoff-hris.md`.

### `F-HIGH-04` — Kontradiksi & Sisa *Stale Content* di Dokumen Payung (`README.md`, `business-rules.md`, `GEMINI.md`)
- **File & Referensi**:
  - `README.md` (baris 22, 41–55, 63)
  - `docs/business-rules.md` (Bag. 1.2, 2.2 #6, 4.1, 4.5, 5.2, 5.3, 6)
  - `GEMINI.md` (Bag. 2.2 *Konfirmasi Custom* & *Busy State*)
- **Masalah Inti**:
  1. `README.md` sangat tertinggal: masih menyebut *"`P-01 s.d. P-20`"* / *"`P-03 s.d. P-20` yang masih perlu dibahas"* (padahal `pending-decisions.md` sudah `23/23` final); masih menyebut *"tombol eksplisit IN dan OUT (tanpa auto-toggle)"* (bertentangan dengan `P-20` *smart default + explicit override*); struktur direktori tidak memuat `docs/openapi/`, `contracts/openapi.yaml`, `docs/enkripsi-data.md`, dan `shared-db/`.
  2. `docs/business-rules.md` Bag. 6 masih menyatakan *"`P-18` (`openapi`) ditunda ke fase berikutnya"* dan hanya mencantumkan `P-01`–`P-21`, **bertentangan** dengan `docs/pending-decisions.md` (`23/23` termasuk `P-18`, `P-22`, `P-23` sudah disepakati).
  3. `docs/business-rules.md` Bag. 5.2 (tabel QA `ess`) masih hanya memiliki **7 modul** (tidak mencantumkan `overtime` dan `exit-clearance-signoff` yang sudah ada di Bag. 2.2 dan di `docs/ess/qa/`); Bag. 5.3 `outbound-sync` masih bertanda `dead-letter [TBD]`; Bag. 2.2 #6 & 4.1 masih menandai metode validasi absensi `[TBD]` padahal sudah dirinci di `hrms/modules/attendance.md`.
  4. `GEMINI.md` Bag. 2.2 masih menyebut `Return/Revisi` dan `Return` di sub-bagian *Konfirmasi Custom* dan *Busy State*, padahal *Dialog View* sudah dibakukan menjadi **`Minta Revisi` (`REQUEST_REVISION`)**.
- **Usulan Perbaikan `[Saran]`**: Lakukan satu kali *editorial sync* pada `README.md`, `business-rules.md`, dan `GEMINI.md` agar seluruh dokumen payung konsisten dengan `pending-decisions.md` (`23/23`) dan 26 spesifikasi modul.

### `F-HIGH-05` — Celah Keamanan `audit_log.actor_type`, `ess_idempotency_key` / `ess_draft_request`, Validasi Switcher `ess → hrms`, & Race Condition Rotasi `blind_index`
- **File & Referensi**:
  - `docs/hrms/database-schema.md` (§2.2 `person`, §2.3 `audit_log`)
  - `docs/ess/database-schema.md` (`ess_draft_request`, `ess_idempotency_key`)
  - `docs/enkripsi-data.md` (§6B)
  - `GEMINI.md` (§3.1 `C-01`, §3.5)
- **Masalah Inti**:
  1. **`audit_log.actor_id` ambigu antar jenis aktor**: Di `database-schema.md`, `actor_id` merujuk `user_account.id`, namun `audit-versioning.md` §6 juga mencatat mutasi dari API client `openapi` dan job sistem (`EXPIRED` SP, `EXPIRED` `NEED_REVISION`). Tanpa kolom `actor_type` (`USER`/`API_CLIENT`/`SYSTEM_JOB`), ID `user_account = 5` dan ID `api_client = 5` akan bertabrakan!
  2. **`ess_idempotency_key` tidak menyimpan `response_body`**: Berbeda dari `hrms.idempotency_key`, `ess_idempotency_key` hanya menyimpan `response_status` tanpa `response_body JSONB`. Saat user menekan *Coba Lagi* pada koneksi mobile timeout, `ess` tidak bisa mengembalikan payload respons awal (mis. ID pengajuan) secara deterministik bila tidak memanggil ulang ke `hrms`. Selain itu `ess_draft_request` belum memiliki kebijakan auto-purge saat karyawan resign/exit atau >30 hari.
  3. **Race Condition Cek Duplikat Saat Rotasi `FIELD_BLIND_INDEX_KEY` (`v1 → v2`)**: Di `enkripsi-data.md` §6B, selama transisi rotasi, baris lama memakai hash `v1` dan baris baru memakai hash `v2`. Karena DB `UNIQUE (tenant_id, nik_blind_index)` tidak mengenali kesamaan nilai antara hash `v1` dan hash `v2`, dua request paralel dengan NIK sama selama jendela rotasi bisa lolos *dual-lookup* aplikasi jika tidak diserialisasi.
  4. **Validasi `employment_id` di API Internal `ess → hrms`**: Perlu penegasan bahwa `hrms` selalu memverifikasi `(sub = user_account_id)` benar-benar pemilik `employment_id` yang dikirim switcher **dan** memeriksa status `employment_status` (blokir `RESIGNED`/`TERMINATED` untuk semua endpoint selain `GET /payslips` dalam masa *read-only* `P-12`).
- **Usulan Perbaikan `[Saran]`**:
  - Tambahkan **`actor_type VARCHAR(20) NOT NULL DEFAULT 'USER'`** pada `audit_log` sejak `V1`.
  - Tambahkan **`response_body JSONB NULL`** pada `ess_idempotency_key` dan jadwalkan pembersihan `ess_draft_request` kedaluwarsa / pasca exit.
  - Tambahkan catatan serialisasi transaksi (mis. `pg_advisory_xact_lock` berbasis `tenant_id`) saat *dual-lookup* pada `enkripsi-data.md` §6B.
  - Masukkan validasi kepemilikan + status aktif `employment_id` sebagai kontrak wajib di seluruh endpoint internal `hrms` yang dipanggil `ess`.

### `F-HIGH-06` — Versi Eksak Spring Boot (Java 25), TTL `Idempotency-Key`, & Sisa `[TBD]` Teknis Pra-Scaffold Gradle
- **File & Referensi**:
  - `GEMINI.md` (§2 Spring Boot, Redis vs DB lock, RustFS S3 API; §2.1 Virtual Threads; §4.1 TTL `Idempotency-Key`)
  - `docs/hrms/modules/payroll.md` (§7)
- **Masalah Inti**:
  - `GEMINI.md` §2 masih menandai **versi minor/patch Spring Boot yang kompatibel penuh dengan Java 25** sebagai `[TBD / PERLU DISKUSI]`. Pilihan Spring Boot 3.5.x vs 4.0.x menentukan versi Gradle, Jackson, Hibernate, Spring Security, Flyway starter, dan ShedLock pada tahap **scaffold monorepo Gradle**!
  - TTL `Idempotency-Key` (`GEMINI.md` §4.1) masih `[TBD]`, padahal kolom `expires_at` dibuat di `V1`.
  - Tiga keputusan bisnis Gelombang 4 (`payroll.md` §7: daftar kategori pegawai pajak khusus v1, kebijakan default THP negatif & join/resign tgl 21–30 pasca cutoff tgl 20, dan formula lembur/pesangon PP 35/2021) masih `[TBD]` — belum memblokir `V1`, tetapi **wajib dikunci sebelum implementasi Gelombang 4**.
- **Usulan Perbaikan `[Saran]`**:
  - Kunci di `GEMINI.md` sebelum scaffold Gradle: versi eksak **Gradle Wrapper**, **Spring Boot**, **Flyway**, **ShedLock (JDBC PostgreSQL)**, **PostgreSQL JDBC**, dan **S3 SDK v2 (RustFS)**; tetapkan TTL default `Idempotency-Key` (mis. **24 jam** untuk absensi/pengajuan/approval, **7 hari** untuk master/mutasi, **90 hari** untuk batch payroll/webhook).
  - Jadwalkan sesi validasi *Senior HR Consultant* khusus 3 item `[TBD]` payroll sebelum masuk Gelombang 4.

---

## 3. Temuan MEDIUM (Perlu Dibakukan Sebelum Implementasi Modul & QA)

### `F-MED-01` — Hilangnya Integritas Referensial pada Kolom `JSONB` (`allowed_site_ids`, `request_types`, `policy_value`)
- **File & Referensi**: `docs/hrms/database-schema.md` (§2.1 `policy_setting`, §3 `attendance_location_rule.allowed_site_ids`, `approval_delegation.request_types`), `docs/hrms/modules/master-policy.md` (§7).
- **Masalah Inti**: `attendance_location_rule.allowed_site_ids JSONB` tidak memiliki FK ke `site(id)`, sehingga bila sebuah `site` dinonaktifkan (`NON_AKTIF`) tidak ada pengecekan referensial dan query reverse-lookup lambat. Begitu juga `policy_setting.policy_value JSONB` masih terbuka diskusinya antara *typed column* vs JSONB.
- **Usulan Perbaikan `[Saran]`**: Ganti `allowed_site_ids JSONB` dengan tabel join **`attendance_location_rule_site (id, tenant_id, rule_id FK, site_id FK)`** dengan `UNIQUE (rule_id, site_id)` dan RLS `tenant_id`. Untuk `policy_setting`, wajibkan validasi skema ketat di Java `record` per `policy_key` (dan pertimbangkan tabel *typed* untuk konfigurasi payroll/pajak).

### `F-MED-02` — Kolom Workflow Hilang pada `overtime_entry`, Enum `approval_step.entity_type` Belum Baku, & Alur Batal Cuti `APPROVED`
- **File & Referensi**: `docs/hrms/database-schema.md` (§3 `overtime_entry`, `approval_step`, `leave_request`), `docs/ess/modules/overtime.md` (§1, §3, §4), `docs/hrms/modules/leave.md` (`BR-LV-08`).
- **Masalah Inti**:
  1. `ess/modules/overtime.md` mewajibkan revisi (`NEED_REVISION`), SLA/backdate (`P-05`/`P-06`), dan lampiran opsional, tetapi `overtime_entry` di `database-schema.md` belum mencantumkan kolom `submitted_at`, `sla_due_at`, `revision_due_at`, dan `attachment_doc_id`.
  2. `approval_step.entity_type` belum memiliki daftar enum resmi (`LEAVE_REQUEST`, `LEAVE_CANCELLATION`, `ATTENDANCE_CORRECTION`, `OVERTIME_ENTRY`, `CAREER_SP_OVERRIDE`, `PAYROLL_REOPEN`).
  3. Pengajuan pembatalan cuti `APPROVED` yang butuh approval atasan (`BR-LV-08`) belum memiliki tabel/kolom penampung (`leave_cancellation_request` atau status pembatalan terpisah) agar status cuti asli tetap `APPROVED` selama pembatalan masih `PENDING`.
- **Usulan Perbaikan `[Saran]`**: Lengkapi 4 kolom workflow pada `overtime_entry`, tetapkan daftar enum `approval_step.entity_type` (via `CHECK` constraint di `V2`), dan tambahkan tabel ringan **`leave_cancellation_request`** di `V2`.

### `F-MED-03` — Constraint Unik Hilang pada `exit_clearance_template` & Indeks Kinerja Query `openapi` `/employees/resigned`
- **File & Referensi**: `docs/hrms/database-schema.md` (§2.1 `exit_clearance_template`, §4 `onboarding_template`, `exit_case`), `contracts/openapi.yaml` (`/employees/resigned`).
- **Masalah Inti**: `exit_clearance_template` dan `onboarding_template` tidak memiliki constraint unik kode/nama per `(tenant_id, company_id)`. Selain itu, `exit_case` tidak memiliki indeks pada `(tenant_id, last_working_day, status)` yang dibutuhkan oleh endpoint `GET /api/v1/employees/resigned?company_code=...&date=...`.
- **Usulan Perbaikan `[Saran]`**: Tambahkan `UNIQUE NULLS NOT DISTINCT` pada `exit_clearance_template` dan `onboarding_template`, serta tambahkan indeks `(tenant_id, last_working_day, status)` pada `exit_case`.

### `F-MED-04` — Celah Traceability QA pada Aturan `BR-*` & Security Cross-Cutting
- **File & Referensi**: `docs/hrms/qa/payroll-test.md`, `leave-test.md`, `attendance-test.md`, `employee-test.md`, `compensation-benefit-test.md`, `docs/ess/qa/*-test.md`, `docs/openapi/qa/integration-gateway-test.md`.
- **Masalah Inti**: Sejumlah aturan bisnis penting belum memiliki skenario uji eksplisit di file `*-test.md`:
  - **`payroll-test.md`**: belum ada skenario positif **`REOPEN` periode `LOCKED` yang berhasil**, **kategori pegawai pajak khusus (`P-22`)**, **THP negatif & `priority_order` potongan (`BR-CB-06`)**, **`pay_date` jatuh di hari libur dimajukan ke hari kerja sebelumnya (`P-13`)**, **pembulatan kelipatan Rp 100 / Rp 1.000 & `FIXED_DIVISOR`/`CALENDAR_DAYS` (`P-14`)**, serta **jadwal rilis slip otomatis (`scheduled_publish_at` + ShedLock `P-16`)**.
  - **`leave-test.md`**: belum ada uji **`BY_SHIFT_SCHEDULE` vs `CALENDAR_DAYS`**, **multi-level approval (1–3 level)**, **batal cuti `APPROVED` lewat hari-H oleh HR**, dan **carry-forward/expire saldo**.
  - **`attendance-test.md`**: belum ada uji **`break_mode = DEDUCT_ACTUAL` / `LOG_ONLY`**, **validasi `require_live_selfie` (2 MB + magic bytes)**, dan **jalur positif koreksi absensi**.
  - **`employee-test.md`**: belum ada uji **MFA wajib untuk role berprivilese tinggi (`P-02`)** dan **prosedur backfill migrasi `Plaintext → Encrypted` (`enkripsi-data.md` §7)**.
  - **`compensation-benefit-test.md`**: belum ada uji **`priority_order`**, **dampak cuti ½ hari pada komponen**, dan **atomic rollback saat import variabel mengandung baris error**.
  - **`openapi/integration-gateway-test.md`**: belum ada uji **inject absensi pada periode `LOCKED` (`409`)** dan **outsourcing `company_code` (klien vs employer)**.
  - **Cross-Cutting Security (`hrms` & `ess`)**: belum ada skenario uji eksplisit untuk **CSRF token missing/invalid**, **XSS escaping pada `template.js`** (`<script>` pada input nama/alasan), dan **internal JWT/mTLS invalid/expired `ess → hrms` (`C-01`)**.
- **Usulan Perbaikan `[Saran]`**: Tambahkan skenario-skenario di atas ke masing-masing file `*-test.md` dan buat 1 file QA keamanan lintas modul (`docs/hrms/qa/security-crosscutting-test.md`) sebelum implementasi selesai.

### `F-MED-05` — Evaluasi Scheduled Job Berbasis Tanggal (`DATE`) Lintas Zona Waktu (`WIB`/`WITA`/`WIT`)
- **File & Referensi**: `docs/hrms/modules/exit-clearance.md` (`BR-EX-04`), `mutation.md` (§7), `disciplinary.md` (`BR-DSC-02`).
- **Masalah Inti**: Job harian yang mengeksekusi `last_working_day`, `effective_date`, dan `end_date` SP bila hanya dijadwalkan 1×/hari pada `00:00 UTC` (`07:00 WIB` / `09:00 WIT`) akan menciptakan celah hingga 9 jam di zona waktu `Asia/Jayapura` (mis. eks-karyawan masih bisa login/absen pagi hari setelah `last_working_day` berakhir).
- **Usulan Perbaikan `[Saran]`**: Tetapkan pola baku bahwa job transisi tanggal berjalan **setiap 1 jam** (idempotent, ber-ShedLock) dan mengevaluasi batas tanggal berdasarkan **`site.timezone`** masing-masing `assignment` (fallback `timezone` Kantor Pusat `company`).

---

## 4. Temuan LOW (Kebersihan Dokumen & Kesiapan Handoff)

### `F-LOW-01` — Salah Referensi `Rule Ref` di 2 Dokumen QA
- **File & Referensi**: `docs/hrms/qa/attendance-test.md` (`TC-ATT-R04` merujuk `BR-EMP-05`, padahal aturan pindah klien tengah bulan adalah `H-06` / `BR-MUT-04`), `docs/hrms/qa/master-policy-test.md` (`TC-MP-R06` merujuk `§3.5 GEMINI`, padahal dynamic `ORDER BY` SQLi berada di **`§3.3 GEMINI`**).
- **Usulan Perbaikan `[Saran]`**: Perbaiki kedua referensi silang tersebut agar *traceability* tetap presisi.

### `F-LOW-02` — Standar Kolom Metadata Audit (`created_at`/`updated_at`) Belum Eksplisit di Handoff Flyway
- **File & Referensi**: `shared-db/flyway-handoff-hris.md` (§2), `shared-db/flyway-handoff-ess.md` (§2), `docs/hrms/database-schema.md` (Konvensi #4).
- **Masalah Inti**: Konvensi menyebut timestamp bertipe `TIMESTAMPTZ`, tetapi tabel ringkasan & handoff Flyway belum menegaskan daftar kolom metadata seragam di setiap tabel (`created_at`, `created_by`, `updated_at`, `updated_by`), berisiko menghasilkan inkonsistensi nama/keberadaan kolom saat agen menghasilkan DDL.
- **Usulan Perbaikan `[Saran]`**: Tambahkan 1 aturan eksplisit di `flyway-handoff-hris.md` & `flyway-handoff-ess.md`: seluruh tabel reguler wajib menyertakan `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`, `created_by BIGINT NULL`, `updated_at TIMESTAMPTZ NOT NULL DEFAULT now()`, `updated_by BIGINT NULL`; tabel *append-only* cukup `created_at`/`occurred_at` + `created_by`/`actor_id`.

### `F-LOW-03` — Dokumen Skema `openapi` Belum Dibuat (Fase 3)
- **File & Referensi**: `docs/openapi/modules/integration-gateway.md` (§4), `inbound-webhook.md` (§4), `outbound-sync.md` (§4).
- **Masalah Inti**: Modul `openapi` mereferensikan tabel `api_client`, `integration_request_log`, `webhook_inbound_log`, dan outbox, namun belum ada `docs/openapi/database-schema.md` maupun keputusan apakah outbox eksternal hidup di schema `hrms` atau `openapi`.
- **Usulan Perbaikan `[Saran]`**: Tidak menghambat `hrms`/`ess`; jadwalkan penyusunan `docs/openapi/database-schema.md` saat memasuki Fase 3.

---

## 5. Checklist Kesiapan Eksekusi Flyway `V1` & Scaffold Gradle

| Area | Status Saat Ini | Syarat Sebelum Eksekusi |
| :--- | :---: | :--- |
| **Arsitektur & Pemisahan 3 Sub-Project** | Siap | Tidak ada dependensi `hrms`/`ess` → `openapi`. |
| **Flyway `hrms` Gelombang 1 (`V1`)** | **Belum Siap** | Selesaikan **`F-CRIT-01`** (RLS safe cast + pola pre-login/ShedLock), **`F-CRIT-02`** (`assignment.manager_user_account_id`), **`F-CRIT-03`** (tambah `org_unit`, `job_position`, `role_assignment.scope_unit_id`), **`F-CRIT-04`** (`UNIQUE NULLS NOT DISTINCT`), **`F-HIGH-01`** (`disciplinary_level_policy` + `announcement`), **`F-HIGH-02`** (daftar tabel non-RLS & PK `audit_log`), **`F-HIGH-03`** (`btree_gist` bootstrap & `EXCLUDE` exact syntax), dan **`F-HIGH-05`** (`audit_log.actor_type`). |
| **Flyway `hrms` Gelombang 2–4 (`V2`–`V4`)** | **Belum Siap** | Selesaikan **`F-CRIT-02`** (`approval_*` → `user_account`), **`F-CRIT-04`** (`payroll_period.period_seq`, `leave_balance.min_balance_allowed`), **`F-CRIT-05`** (`attendance_log` lengkap), **`F-HIGH-01`** (`payroll_run_employee`, kolom `leave_type`/`payroll_component`/`exit_case`), **`F-HIGH-02`** (deferred FK `V2→V4`), dan **`F-MED-01`/`02`/`03`**. |
| **Flyway `ess` (`V1__init_ess.sql`)** | Hampir Siap | Perbaiki ekspresi RLS `NULLIF(...)` (**`F-CRIT-01`**) dan tambahkan `response_body JSONB` pada `ess_idempotency_key` (**`F-HIGH-05`**). |
| **Scaffold Monorepo Gradle** | **Perlu 1 Keputusan** | Kunci versi eksak **Spring Boot + Gradle Wrapper + Java 25 toolchain + Flyway + ShedLock** (**`F-HIGH-06`**). |
| **Kontrak `contracts/openapi.yaml`** | Hampir Siap | Perbaiki `nullable: true` di OpenAPI 3.1.0 & jelaskan aturan `company_code` outsourcing (**`F-CRIT-05`**). |

---

## 6. Verdict Akhir

### **Verdict: `CONDITIONAL GO`**

Blueprint proyek HRIS ini **layak lanjut ke tahap implementasi Flyway `V1` dan scaffold monorepo Gradle**, **SETELAH** revisi terfokus (estimasi 1 sesi penyelarasan dokumen singkat) untuk menutup seluruh blocker **`V1` & scaffold** berikut:
1. **Wajib sebelum menulis `shared-db/migrations/hrms/V1__init_foundation.sql`** *(karena file migrasi Flyway bersifat immutable begitu dijalankan)*:
   - **`F-CRIT-01`**: Rumus RLS aman `NULLIF(current_setting('app.tenant_id', true), '')::bigint` + strategi resmi pre-login & ShedLock per-tenant.
   - **`F-CRIT-02`**: Referensi aktor workflow/manager ke `user_account(id)` (mendukung `CLIENT_SUPERVISOR` & non-karyawan).
   - **`F-CRIT-03`**: Penambahan tabel `org_unit`, `job_position`, dan kolom `role_assignment.scope_unit_id`.
   - **`F-CRIT-04`**: Ganti `UNIQUE (... COALESCE(...))` menjadi `UNIQUE NULLS NOT DISTINCT` (dan siapkan `period_seq` & `min_balance_allowed` di `database-schema.md`).
   - **`F-HIGH-01`, `F-HIGH-02`, `F-HIGH-03`, `F-HIGH-05`**: Lengkapi kolom `disciplinary_level_policy`, `audit_log.actor_type` + keputusan partisi PK `audit_log`, script *bootstrap* `btree_gist`, dan daftar tabel global non-RLS.
2. **Wajib sebelum scaffold monorepo Gradle**:
   - **`F-HIGH-06`**: Kunci versi eksak Spring Boot, Gradle, Flyway, ShedLock, dan TTL default `Idempotency-Key` di `GEMINI.md`.
3. **Wajib sebelum Gelombang 2–4 & Fase 3**:
   - **`F-CRIT-05`**, sisa **`F-HIGH-01`**, **`F-HIGH-04`**, serta item **`MEDIUM`** (`F-MED-01` s.d. `F-MED-05`).
