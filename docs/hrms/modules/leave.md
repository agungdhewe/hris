# Modul: Cuti, Izin & Workflow Approval (`hrms/leave`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Gelombang 2 — Operasional Harian)
- **Pemilik Bisnis**: HR Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Mengelola master jenis cuti dinamis (`leave_type`), saldo/kuota cuti (`NUMERIC(5,2)` dengan *reserve* saat `SUBMIT`), pengajuan cuti (penuh & **½ hari**), izin (**telat** & **pulang cepat**), **cuti *advance*** (saldo negatif terbatas), serta mesin **workflow approval** (`Approve` / **`Minta Revisi` [`REQUEST_REVISION` → `NEED_REVISION`]** / `Reject`, SLA, `BACKDATE`, eskalasi `OVERDUE`, delegasi non-transitif, dan *multi-level approval* 1–3 level).

### In-Scope (v1)
- Master **`leave_type` dinamis** dengan 4 kategori perilaku tetap (`QUOTA_PAID`, `NON_QUOTA_PAID`, `SICK`, `UNPAID` — `H-02`).
- Saldo cuti **`leave_balance`** (`entitled`, `used`, `reserved`, `carried_forward`, `expires_at`) + ledger mutasi **`leave_balance_ledger`**.
- Pengajuan cuti penuh, **cuti ½ hari (awal/akhir shift)**, **izin telat**, **izin pulang cepat**, dan **pembatalan cuti `APPROVED`**.
- **Cuti *advance*** (`allow_negative_balance`, `max_negative_days`, badge `ADVANCE_LEAVE`).
- **Workflow approval bersama**: status `DRAFT` / `PENDING` / `NEED_REVISION` / `APPROVED` / `REJECTED` / `CANCELLED` / `EXPIRED`, SLA + `BACKDATE`, Reminder → Eskalasi `OVERDUE`, delegasi non-transitif, dan 1–3 level approval.
- Nonaktif pada mode ***Payroll Only*** (`module_toggle`).

### Out-of-Scope (v1)
- *Leave encashment* otomatis (dibahas sebagai komponen *final payroll* di modul `exit-clearance` / `payroll`).
- Tukar kuota cuti lintas karyawan.

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`HR_ADMIN`** | Kelola `leave_type`, alokasi/adjustment saldo (alasan wajib + audit), proses pengecualian *backdate* darurat, lihat semua pengajuan, dan bertindak sebagai penerima eskalasi bila dikonfigurasi. | `employer_company_id` yang ditugaskan (RLS `tenant_id`). |
| **Atasan Langsung / Approver Level 1–3** | `Approve` / `Minta Revisi` / `Reject` pengajuan bawahannya sesuai routing efektif (termasuk dari `CLIENT_SUPERVISOR` pada *outsourcing* untuk operasional harian). | Bawahan langsung / `work_company_id` & `site_id` aktif. |
| **Delegasi Aktif** | Memproses pengajuan dalam rentang tanggal & tipe yang didelegasikan (**tidak transitif** — `H-05`). | Antrian milik pemberi delegasi saja. |
| **`PAYROLL_OFFICER`** | *Read-only* rekap `UNPAID` / saldo negatif saat *final payroll*. | `employer_company_id` yang ditugaskan. |
| **`AUDITOR`** | *Read-only* pengajuan, ledger saldo, delegasi, & `audit_log`. | Sesuai `tenant_id` / `company_id`. |
| **`EMPLOYEE`** | Ajukan/revisi/batalkan pengajuan miliknya & lihat saldo miliknya via API `ess`. | `own data` saja (`employment_id` aktif). |

---

## 3. Aturan Bisnis & Validasi

- **`BR-LV-01` — `leave_type` Dinamis (`H-02`)**: 4 kategori perilaku tetap (`QUOTA_PAID`, `NON_QUOTA_PAID`, `SICK`, `UNPAID`), sedangkan nama/jenis cuti bebas ditambah/diubah/`NON_AKTIF` oleh HR dengan konfigurasi: metode *accrual* (`LUMP_SUM` / `MONTHLY` / `ANNIVERSARY`), *carry-forward* & bulan hangus, `allow_half_day`, `require_attachment` (mis. surat dokter setelah *N* hari), `max_days_per_request`, `day_count_basis` (`BY_SHIFT_SCHEDULE` vs `CALENDAR_DAYS`), `allow_negative_balance`, dan `max_negative_days`.
- **`BR-LV-02` — *Reserve* Saldo Saat `SUBMIT` (`H-02`)**:
  - Saldo memakai **`NUMERIC(5,2)`**: `available = entitled + carried_forward - used - reserved`.
  - Saat `SUBMIT` (`PENDING`), hari cuti langsung di-***reserve*** dalam transaksi **`SELECT ... FOR UPDATE`** pada baris `leave_balance` + DB `CHECK` constraint (bila `allow_negative_balance = false`).
  - `APPROVED` (level terakhir) memindahkan `reserved → used`; `REJECTED` / `CANCELLED` / `EXPIRED` melepas `reserved`.
- **`BR-LV-03` — Cuti *Advance* (`H-02`)**: bila `allow_negative_balance = true`, saldo boleh minus maksimal `-max_negative_days`. Pengajuan yang membuat saldo `< 0` wajib menampilkan badge **`ADVANCE_LEAVE`** (dan opsional memicu approval tambahan HR/Dept Head). *Accrual* periode berikutnya otomatis melunasi saldo negatif.
- **`BR-LV-04` — Overlap & Matriks Kompatibilitas (`P-03`, `P-04`)**:
  - **Memblokir overlap**: `PENDING`, `APPROVED`, `NEED_REVISION`. **Tidak memblokir**: `DRAFT`, `REJECTED`, `CANCELLED`, `EXPIRED`.
  - Pada 1 `shift_work_date`: cuti penuh / sakit / tidak masuk menolak semua kombinasi; **izin telat + izin pulang cepat** diizinkan (selama jam valid); duplikat tipe sama ditolak; **cuti ½ hari (awal shift) + pulang cepat** diizinkan; **cuti ½ hari (akhir shift) + telat** diizinkan; kombinasi paruh shift sama ditolak.
  - Titik potong cuti ½ hari diambil dari titik tengah jam kerja bersih shift.
- **`BR-LV-05` — Fitur Revisi & Batas Waktu (`P-03`, `H-05`)**: `REQUEST_REVISION` (`Minta Revisi`) wajib alasan dan mengubah status ke **`NEED_REVISION`** (tetap mengunci tanggal & saldo *reserved*). Bila pemohon tidak merevisi hingga batas waktu (*configurable*, default **3 hari kerja** atau melewati `attendance_cutoff`), status otomatis menjadi **`EXPIRED`** dan tanggal serta `reserved` dilepas.
- **`BR-LV-06` — SLA, `BACKDATE`, & Eskalasi (`P-05`, `P-06`, `H-05`)**:
  - SLA *configurable* per jenis (basis hari kerja; jam untuk izin telat/pulang cepat). Batas efektif = mana yang lebih cepat antara SLA atau **`attendance_cutoff`**.
  - **`BACKDATE`**: start SLA dari `submitted_at`, batas hari *configurable* (pengecualian darurat via HR Admin + alasan/lampiran/audit), diberi badge **`BACKDATE`**, ditolak mutlak pada periode `LOCKED`/`CLOSED`.
  - **`OVERDUE`**: alur **Reminder → Eskalasi** (tanpa auto-approve/auto-reject default); penerima eskalasi *configurable* checklist (`NOTIFY_ONLY` atau default **`ACTIONABLE_APPROVE`** dengan jejak `acted_by` + `escalated_from`).
  - Mendukung **`1–3` level approval** *configurable* per jenis pengajuan.
- **`BR-LV-07` — Delegasi Approval Non-Transitif (`P-07`, `H-05`)**:
  - Lintas unit/company & batas durasi (default maks 30 hari) *configurable* (hard limit: 1 `tenant` & sesuai cakupan akses).
  - Hard rules: tolak *self-approval*, *self-delegation*, *circular delegation* (`A → B → A`), dan delegasi ke karyawan non-aktif / sedang proses exit.
  - **Dilarang transitif**: bila `A → B` dan `B → C`, **`C` tidak mewarisi** antrian `A`.
  - Saat delegasi berakhir, item `PENDING` kembali ke approver asli (`acted_by` + `delegated_from` tetap tercatat untuk aksi sebelumnya).
- **`BR-LV-08` — Pembatalan Cuti `APPROVED` (`H-02`)**: Sebelum hari-H & belum `LOCKED`, karyawan dapat mengajukan batal cuti (default butuh approval atasan → `used` kembali). Setelah hari-H hanya HR Admin (alasan + audit). Pada periode `LOCKED`/`CLOSED`/`PAID` ditolak (`P-08`).
- **`BR-LV-09` — Mutasi Atasan (`P-09`)**: Sebelum `effective_date`, routing tidak berubah. Saat `effective_date`, pengajuan `PENDING` default dialihkan ke atasan baru (*configurable* `TETAP_DI_ATASAN_LAMA` untuk `work_date` lama). Bila atasan keluar/pindah, antrian `PENDING` dialihkan ke pengganti / atasan di atasnya / HR Admin.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Entitas bisnis utama** *(PK: `BIGINT GENERATED BY DEFAULT AS IDENTITY`, RLS `tenant_id`)*:
  - `leave_type` (`code`, `name`, `behavior_category`, `accrual_method`, `carry_forward_max`, `expire_month`, `allow_half_day`, `day_count_basis`, `allow_negative_balance`, `max_negative_days`, `require_attachment`, `is_active`, `version`)
  - `leave_balance` (`employment_id`, `leave_type_id`, `period_year`, `entitled`, `carried_forward`, `used`, `reserved`, `expires_at`, `version`)
  - `leave_balance_ledger` (*append-only*: `ACCRUAL`, `RESERVE`, `RELEASE`, `DEDUCT`, `REVERSAL`, `ADJUSTMENT`, `CARRY_FORWARD`, `EXPIRE`)
  - `leave_request` (`employment_id`, `leave_type_id`, `request_kind`: `FULL_DAY`/`HALF_DAY_START`/`HALF_DAY_END`/`LATE_IN`/`EARLY_OUT`, `start_date`, `end_date`, `total_days`, `status`, `is_backdate`, `is_advance_leave`, `revision_due_at`, `sla_due_at`, `submitted_at`, `reason`, `attachment_doc_id`, `version`)
  - `approval_step` (`entity_type`, `entity_id`, `level`, `assigned_approver_id`, `acted_by_id`, `delegated_from_id`, `escalated_from_id`, `status`, `reason`, `acted_at`)
  - `approval_delegation` (`delegator_employment_id`, `delegate_employment_id`, `request_types`, `start_date`, `end_date`, `status`: `ACTIVE`/`REVOKED`/`EXPIRED`)
- **Dokumen terkait (RustFS)**: lampiran izin/surat dokter (maks 5 MB, *magic bytes*, *streaming proxy* terotorisasi — `P-19`, `H-07`).
- **Kebijakan penghapusan data**:
  - `leave_type`: **`NON_AKTIF`** (dilarang `HARD_DELETE` bila sudah dipakai).
  - `leave_balance_ledger` & `approval_step`: **`IMMUTABLE`** (koreksi lewat entri `ADJUSTMENT`/`REVERSAL`).
  - `leave_request`: `DRAFT` boleh **`HARD_DELETE`**; status lain **`IMMUTABLE`** (pembatalan mengubah status ke `CANCELLED`, bukan menghapus baris).
  - `approval_delegation`: **`REVOKED`** (tidak dihapus permanen).
- **Audit log**: seluruh keputusan approval, `REQUEST_REVISION`, `REJECT`, adjustment saldo, *override* *backdate*, pembuatan/pencabutan delegasi, serta pembatalan cuti `APPROVED` wajib masuk `audit_log` beserta `reason`.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada `SUBMIT`, `REVISE`, `CANCEL`, `APPROVE`, `REQUEST_REVISION`, `REJECT`, dan pembuatan delegasi.
- **Konkurensi**:
  - `SELECT ... FOR UPDATE` pada `leave_balance` saat `RESERVE`/`DEDUCT`/`RELEASE` + `CHECK` constraint DB.
  - Lock per `employment_id` saat validasi overlap `BR-LV-04`.
  - `SELECT ... FOR SHARE` pada `payroll_period` saat `SUBMIT`/`APPROVE` (`C-04`) agar tidak *race condition* dengan `LOCK` payroll.
  - Scheduled job reminder/eskalasi SLA, `EXPIRED` `NEED_REVISION`, dan *accrual* dilindungi **ShedLock** (`GEMINI.md` 4.4).
- **Dampak Lock Period**: pengajuan/approval/pembatalan yang menyentuh periode `LOCKED`/`CLOSED` ditolak (`409 Conflict`).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **Modul lain di `hrms`**: terhubung ke `attendance` (status izin telat/pulang cepat/cuti ½ hari pada rekonsiliasi harian), `payroll` (`UNPAID`, dampak cuti ½ hari ke tunjangan harian, & peringatan saldo negatif saat *final payroll*), `exit-clearance` (saldo cuti & alihkan antrian approval), dan `notification_outbox` (notifikasi in-app & email netral `4.6`).
- **`ess`**: menyediakan `leave-permission`, `approval`, `approval-delegation`, `leave-balance-summary`, dan `notification-announcement`. Tidak ada duplikasi saldo/pengajuan di schema `ess` (`H-04`).
- **`openapi` (fase berikutnya)**: DTO/event status cuti/approval menyertakan `Idempotency-Key`, `shift_work_date`, dan SLA timestamp UTC.

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Validasi aturan cuti regulasi khusus (cuti haid, melahirkan, keguguran, dll.) bersama *Senior HR Consultant* sebelum *go-live*.
- `[TBD / PERLU DISKUSI]` Apakah lampiran surat sakit wajib sejak hari ke-1 atau setelah *N* hari (default *configurable* di `leave_type`).
