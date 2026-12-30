# Modul: Penggajian, Pajak & Slip Gaji (`hrms/payroll`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Gelombang 4 — Kompensasi & Payroll)
- **Pemilik Bisnis**: Payroll Officer / Finance (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menjalankan seluruh siklus penggajian dari **`payroll_period`** dan **`payroll_run`** (`REGULAR` / `OFF_CYCLE`), kalkulasi prorata & pembulatan (`BigDecimal`), **kalkulasi pajak PPh 21 TER / Pasal 17 dalam class terisolasi (`hris.hrms.payroll.tax` — `P-22`)**, snapshot **`site_id` & `tax_office_id` (`P-23`)**, idempotency penuh, *lock period* & `REOPEN` resmi (`P-08`), `payroll_adjustment` (rapel — `P-17`), penerbitan slip gaji ke `ess` (`P-16`), serta export batch PDF privat (untuk mode ***Payroll Only***).

### In-Scope (v1)
- Pemisahan tegas **`payroll_period`** (`OPEN → CUT_OFF → LOCKED → CLOSED`) dan **`payroll_run`** (`REGULAR`/`OFF_CYCLE`: `DRAFT → CALCULATED → LOCKED → PAID → CLOSED` — `C-04`).
- Berjalan ***standalone*** pada mode ***Payroll Only*** (hanya bergantung pada `master-policy`, `employee` minimal, `compensation-benefit`, dan import rekap variabel).
- Jadwal cutoff/pay_date hierarkis (`P-13`), 4 metode prorata + *split* segmen (`P-14`), pembulatan `BigDecimal` (`4–6` desimal antara; `0` desimal akhir `HALF_UP` + opsi kelipatan).
- Kalkulasi PPh 21 (**TER Jan–Nov** dengan agregasi bruto bulanan + **Pasal 17 Des/masa terakhir**), metode **`GROSS`/`NETT`/`GROSS_UP`/`MIX`**, serta **kategori pegawai khusus** (`P-22`).
- Tabel referensi pajak & BPJS ber-`effective_date` (`tax_ter_rate`, `tax_ptkp`, `tax_article17_bracket`, `bpjs_rate_cap`).
- Snapshot `site_id` & `tax_office_id` per baris payroll saat `CALCULATED`/`LOCKED` (`P-23`).
- `HARD_BLOCK` *final payroll* jika `exit-clearance` belum selesai (+ *override* darurat *configurable* — `P-11`).
- **`payroll_adjustment`** (rapel/koreksi pasca `PAID` — `P-17`) & ***immutable calculation snapshot***.
- Rilis slip gaji *configurable* (default manual **`PUBLISH`** setelah `PAID` + jadwal rilis) & **export batch PDF privat di RustFS** (`P-16`).

### Out-of-Scope (v1)
- Konsolidasi pajak/BPJS gabungan lintas NPWP `employer_company_id` berbeda (`P-21`).
- Transfer bank otomatis via host-to-host / API bank & pelaporan langsung DJP/BPJS (`openapi` fase 3 — `P-18`).
- Billing / invoice klien *outsourcing* (`P-21`).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`PAYROLL_OFFICER`** | Kelola `payroll_period`, `payroll_run` (`CALCULATE`, `LOCK`, `MARK_PAID`, `PUBLISH` slip), `payroll_adjustment`, import variabel, export laporan & batch PDF slip. | `employer_company_id` yang ditugaskan (RLS `tenant_id`). |
| **Approver `REOPEN` / Pejabat Khusus** | Eksekusi/setujui `REOPEN` periode `LOCKED` (belum `PAID`) — *configurable* per `tenant`/`company` (`P-08`). | Sesuai `employer_company_id`. |
| **`AUDITOR`** | *Read-only* hasil run, snapshot, adjustment, laporan pajak per `tax_office`, & `audit_log`. | Sesuai `tenant_id` / `company_id`. |
| **`HR_ADMIN`** | Tidak dapat memodifikasi kalkulasi/lock/publish payroll kecuali diberi peran khusus. | — |
| **`CLIENT_SUPERVISOR`** *(Outsourcing)* | **Dilarang keras** mengakses data payroll/slip gaji (`C-02`). | — |
| **`EMPLOYEE`** | Hanya melihat/mengunduh slip gaji **miliknya** yang sudah **di-`PUBLISH`** via `ess` (`P-16`, `P-12`). | `own data` saja (`employment_id`). |

---

## 3. Aturan Bisnis & Validasi

- **`BR-PR-01` — Pemisahan `payroll_period` vs `payroll_run` (`C-04`)**:
  - `payroll_period`: `OPEN → CUT_OFF → LOCKED → CLOSED`.
  - `payroll_run` (`REGULAR` atau `OFF_CYCLE`): `DRAFT → CALCULATED → LOCKED → PAID → CLOSED`.
  - Beberapa `payroll_run` (`OFF_CYCLE`) dapat hidup dalam 1 bulan pajak yang sama tanpa melanggar status `LOCKED`/`CLOSED` run reguler.
- **`BR-PR-02` — Kalkulasi Prorata & Pembulatan (`P-14`)**:
  - Mengikuti konfigurasi hierarkis (`tenant` → `company` → `pay_group`): `WORKING_DAYS`, `CALENDAR_DAYS`, `FIXED_30_DAYS`, atau `FIXED_DIVISOR` (plus *split* segmen bila ada perubahan gaji tengah periode).
  - Kalkulasi antara memakai **`BigDecimal` skala 4–6 (`HALF_UP`)**; pembulatan akhir default **0 desimal / Rupiah penuh (`HALF_UP`)** + opsi kelipatan (Rp 100 / Rp 1.000).
- **`BR-PR-03` — PPh 21 TER / Pasal 17 & Isolasi Class (`P-22`)**:
  - Seluruh logika pajak diisolasi dalam **`hris.hrms.payroll.tax`** dengan tarif DB ber-`effective_date` (**dilarang *hardcode* angka tarif**).
  - **Januari–November (bukan masa terakhir)**: wajib **TER** dengan **agregasi bruto seluruh pembayaran** (`REGULAR` + `OFF_CYCLE` + THR + bonus + lembur + rapel) pada bulan pajak yang sama.
  - **Desember / masa pajak terakhir (termasuk resign)**: hitung PPh 21 setahun dengan tarif progresif **Pasal 17 (5%–35%)** atas PKP (dikurangi biaya jabatan/pensiun, iuran pensiun, zakat/sumbangan wajib via pemberi kerja, dan PTKP), lalu kurangi total PPh 21 yang sudah dipotong sebelumnya.
  - Mendukung **`GROSS`**, **`NETT`**, **`GROSS_UP`**, dan **`MIX`** per karyawan/komponen, serta **kategori pegawai khusus** selain pegawai tetap.
- **`BR-PR-04` — *Immutable Snapshot* & `tax_office` (`C-04`, `P-23`)**:
  - Saat `CALCULATED`/`LOCKED`, backend menyimpan *snapshot* parameter (gaji, prorata, PTKP, tarif TER/BPJS, hari kerja, **`site_id`**, **`tax_office_id`**). Perubahan master data/pindah cabang di kemudian hari tidak pernah mengubah histori run. Pada mode ***Payroll Only*** (`assignment.site_id` boleh `NULL`), `site_id` di snapshot boleh `NULL` sedangkan **`tax_office_id` wajib `NOT NULL`** (fallback ke `tax_office` Kantor Pusat `employer_company_id` — `F-HIGH-03`).
  - Export/rekap pajak mendukung pengelompokan per **`tax_office_id` (KPP/NITKU)** maupun konsolidasi per **`company`**.
- **`BR-PR-05` — Lock Period & `REOPEN` (`P-08`)**:
  - Run/periode `LOCKED` (belum `PAID`): koreksi hanya melalui **`REOPEN` resmi** (alasan & `audit_log` wajib; aturan approval/otorisasi `REOPEN` *configurable* per `tenant`/`company`).
  - Run/periode `PAID` / `CLOSED`: **dilarang `REOPEN`/ubah histori**; seluruh selisih wajib lewat **`payroll_adjustment`** (`P-17`).
- **`BR-PR-06` — `payroll_adjustment` / Rapel (`P-17`)**: Wajib menyimpan `reference_period_id`, komponen asal, alasan wajib, approver (*configurable*), dan `audit_log`. Tampil sebagai **baris terpisah** pada slip gaji; disalurkan ke periode berikutnya (default) atau **`OFF_CYCLE` run**.
- **`BR-PR-07` — Blokir *Final Payroll* (`P-11`)**: Karyawan dalam proses `exit_case` tidak dapat difinalisasi *final payroll*-nya bila masih ada item wajib `OPEN`/`REJECTED`, kecuali ada *override* darurat berotorisasi (`audit_log` wajib).
- **`BR-PR-08` — Rilis Slip Gaji & Batch PDF (`P-16`)**:
  - Mode rilis **configurable hierarkis**: default **Manual `PUBLISH` setelah `PAID`** (+ opsi jadwal rilis ber-ShedLock) atau otomatis saat `PAID`/`CLOSED`.
  - **Hard rule**: slip `DRAFT`/`CALCULATED`/`LOCKED` dilarang tampil di `ess`.
  - Mendukung **export batch PDF privat di RustFS** (mis. untuk klien *konsultan payroll* tanpa `ess`).
- **`BR-PR-09` — Cegah Double-Run & Konsistensi Lembur (`P-15`)**: Tidak boleh ada 2 `payroll_run` `REGULAR` aktif untuk `(company_id, pay_group_id, period_id)` yang sama. Sumber lembur diambil dari satu pintu `overtime_entry`.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Entitas bisnis utama** *(PK: `BIGINT GENERATED BY DEFAULT AS IDENTITY`, RLS `tenant_id`)*:
  - `payroll_period` (`company_id`, `pay_group_id`, `period_year`, `period_month`, `attendance_start`, `attendance_cutoff`, `pay_period_start`, `pay_period_end`, `pay_date`, `status`, `version`)
  - `payroll_run` (`payroll_period_id`, `run_type`: `REGULAR`/`OFF_CYCLE`, `run_code`, `status`, `total_gross`, `total_deduction`, `total_net`, `publish_mode`, `published_at`, `scheduled_publish_at`, `version`)
  - `payroll_run_snapshot` (`payroll_run_id`, `employment_id`, `site_id`, `tax_office_id`, `ptkp_status`, `tax_category`, `tax_method`, `snapshot_json` JSONB)
  - `payroll_line` (`payroll_run_id`, `employment_id`, `payroll_component_id`, `component_category`, `amount` NUMERIC(18,2), `reference_period_id` NULL, `notes`)
  - `payroll_adjustment` (`employment_id`, `reference_period_id`, `target_run_id` NULL, `payroll_component_id`, `amount`, `reason`, `status`, `approved_by`)
  - `payslip_document` (`payroll_run_id`, `employment_id`, `storage_key`, `is_published`, `published_at`)
  - Referensi regulasi ber-`effective_date`: `tax_ter_rate`, `tax_ptkp`, `tax_article17_bracket`, `bpjs_rate_cap`.
- **Dokumen terkait (RustFS)**: PDF slip gaji & export batch PDF (bucket privat, *streaming proxy* ber-header anti-XSS `P-19`/`H-07`).
- **Kebijakan penghapusan data**:
  - `payroll_period`, `payroll_run`, `payroll_run_snapshot`, `payroll_line`, `payslip_document`, `payroll_adjustment`: **`IMMUTABLE`** sejak `LOCKED`/`PAID`/`CLOSED`. Run `DRAFT` belum pernah `LOCKED` boleh di-`SOFT_DELETE` / dibatalkan (`CANCELLED` + alasan).
- **Audit log**: seluruh transisi (`CALCULATED`, `LOCKED`, `REOPEN`, `PAID`, `CLOSED`, `PUBLISH`/tarik slip), `payroll_adjustment`, *override* `exit-clearance`, export batch PDF/CSV, dan *unmask* nominal wajib masuk `audit_log`.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` dan *business uniqueness* per `(company_id, pay_group_id, period_id, run_type/run_code)` untuk `CALCULATE`, `LOCK`, `REOPEN`, `MARK_PAID`, `PUBLISH`, dan export batch.
- **Konkurensi (`C-04`)**:
  - Gunakan **PostgreSQL row lock (`SELECT ... FOR UPDATE`)** pada `payroll_period` saat `LOCK` (berkoordinasi dengan `SELECT ... FOR SHARE` pada mutasi harian `attendance`/`leave`/`compensation`) agar mustahil terjadi *race condition* TOCTOU.
  - Job jadwal rilis slip (`scheduled_publish_at`) dan generator batch PDF dilindungi **ShedLock**.
- **Dampak UI (`GEMINI.md` 2.2)**: tombol **`Lock Payroll`**, **`Reopen`**, dan **`Publish Slip`** wajib menampilkan **custom dialog konfirmasi + ringkasan dampak** (jumlah karyawan, periode, total nominal) dan *busy state* (`cursor: wait`).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **Modul lain di `hrms`**: mengonsumsi data dari `master-policy`, `employee`, `compensation-benefit`, `attendance` (`attendance_summary` & `overtime_entry`), `leave` (`UNPAID` & saldo negatif), `exit-clearance` (`HARD_BLOCK`), serta menulis notifikasi rilis slip ke `notification_outbox` (`4.5`/`4.6` — **tanpa nominal gaji di isi email**).
- **`ess`**: menampilkan slip gaji yang sudah **`is_published = true`** melalui `ess/payslip` (termasuk mode *read-only* 90 hari pasca exit `P-12`). Tidak ada tabel payroll yang diduplikasi di schema `ess` (`H-04`).
- **`openapi` (fase berikutnya)**: DTO/export bank & akuntansi wajib membawa idempotency key per batch run (`P-18`).

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Daftar lengkap **kategori pegawai pajak khusus** selain pegawai tetap yang wajib aktif di v1 (`P-22`).
- `[TBD / PERLU DISKUSI]` Kebijakan default penanganan **THP negatif** (*carry-forward* otomatis potongan sukarela vs *manual review*) & perlakuan ***join/resign* setelah cutoff tgl 20** (`C-05`).
- `[TBD / PERLU DISKUSI]` Formula pengali lembur resmi & pesangon/kompensasi PKWT (PP 35/2021) — validasi bersama *Senior HR Consultant*.
