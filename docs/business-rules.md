# Business Rules & QA Blueprint — HRIS

> Dokumen ini memuat ringkasan bisnis, batasan cakupan, daftar modul, template dokumentasi modul, kebijakan bisnis inti, dampak lintas sub-project, dan rencana skenario testing.
> Standar teknis, stack, keamanan, dan arsitektur berada di [`GEMINI.md`](../GEMINI.md).
> Keputusan yang ditunda untuk pembahasan tim dicatat di [`docs/pending-decisions.md`](pending-decisions.md).
> Setiap detail yang belum disepakati ditandai dengan `[TBD / PERLU DISKUSI]`.

---

## 1. Brief Sistem & Cakupan (v1 vs Fase Berikutnya)

### 1.1 Tujuan Sistem
Menyediakan platform HRIS terintegrasi yang terdiri dari 3 sub-project terpisah:
- **`hrms`**: pusat operasional HR, master data organisasi/karyawan, kebijakan & kalender, absensi/shift, cuti, karier/SP/mutasi, onboarding, exit clearance, kompensasi & benefit dasar, payroll, dan audit/versioning.
- **`ess`**: aplikasi mobile web (responsive) bagi karyawan dan atasan untuk layanan mandiri (pengajuan cuti/izin termasuk telat & pulang cepat, approval, delegasi approval, absensi, notifikasi/pengumuman, slip gaji, saldo cuti & rekap kehadiran).
- **`openapi`**: gateway integrasi eksternal yang terpisah dari `hrms` dan `ess`, namun menyepakati kontrak data/DTO/event bersama.

### 1.2 Batasan Cakupan v1 vs Fase Berikutnya

| Area | Cakupan v1 (Awal) | Fase Berikutnya `[TBD / PERLU DISKUSI]` |
| :--- | :--- | :--- |
| **Prioritas 1:** Inti HR (`hrms`) | Kerangka utama: master karyawan, dokumen sensitif (KTP, KK, foto profil, dll.), struktur organisasi dasar, onboarding checklist, karier, SP, mutasi, exit clearance, master kalender/kebijakan, absensi, shift, cuti, kompensasi & benefit dasar, payroll inti, audit log & versioning. | Rekrutmen/ATS, performance appraisal/OKR, LMS/training, succession planning, benefit fleksibel lanjutan, multi-negara/multi-mata uang. |
| **Prioritas 2:** Layanan Mandiri (`ess`) | Mendukung `hrms` agar input tidak bottleneck di tim HR: pengajuan cuti/izin (termasuk pulang cepat & telat), approval & delegasi approval, absensi (termasuk tombol eksplisit IN/OUT untuk shift irregular/lintas hari), saldo cuti & rekap kehadiran, slip gaji, notifikasi/pengumuman. | Klaim/reimbursement lanjutan, permintaan perubahan data pribadi self-service dengan approval berlapis `[TBD / PERLU DISKUSI]`, push notification native/PWA offline. |
| **Prioritas 3:** Integrasi Eksternal (`openapi`) | *Dikembangkan kemudian* — saat ini cukup menjaga pemisahan batas arsitektur & kontrak data dasar agar siap ditambahkan. | Gateway konektivitas eksternal ke `hrms` (mesin absensi, bank payroll, pajak/BPJS, ERP/akuntansi, IdP), webhook, marketplace connector. |

---

### 1.3 Model Implementasi (4 Skenario — Fondasi Disepakati)

Satu sistem dirancang mendukung 4 skenario melalui pola **`tenant` → `company`**, pemisahan **`person` → `employment` → `assignment`**, serta ***feature flag / module toggle*** (detail teknis di [`GEMINI.md`](../GEMINI.md)):

| Skenario | Gambaran Model Data | Catatan Bisnis |
| :--- | :--- | :--- |
| **1 Perusahaan** | 1 `tenant`, 1 `company`, 1 `person` = 1 `employment` = 1 `assignment`. | UI tetap sederhana (pemilih perusahaan disembunyikan). |
| **Group (Lintas Perusahaan)** | 1 `tenant`, banyak `company`; karyawan dapat bekerja lintas perusahaan dalam grup. | Perlu RBAC multi-`company` & kejelasan entitas pembayar gaji vs atasan/lokasi kerja. |
| **Outsourcing** | `employer_company_id` = perusahaan outsource; `assignment.work_company_id` = perusahaan klien. | Operasional harian (shift/absensi/atasan) mengikuti klien; kontrak/SP/payroll di perusahaan outsource. |
| **Konsultan Payroll** | 1 `tenant` konsultan dengan banyak `company` klien; mode ***Payroll Only***. | Modul HR non-payroll & `ess` dapat dimatikan; input absensi/variabel dapat via import/rekap. |

> Prioritas rilis UI/QA pertama & detail lintas perusahaan sudah disepakati di [`docs/pending-decisions.md`](pending-decisions.md) (`P-21`): fokus v1 dimulai dari **1 Perusahaan** (+ uji dasar *Payroll Only* standalone), skema mendukung 1 maupun >1 `employment` untuk *group* (konsolidasi pajak/BPJS lintas `company` di fase lanjut), *billing/invoice* *outsourcing* di luar cakupan HRIS v1 (cukup export/rekap per `work_company_id`/klien), dan multi-zona waktu memakai UTC (`TIMESTAMPTZ`) + `timezone` IANA per `company`/lokasi kerja.

**Aturan Data 4 Skenario (Disepakati — `H-06`)**:
- **Mode *Payroll Only***: kolom `assignment` (`unit_id`, `position_id`, `shift_id`, `work_company_id`) boleh **`NULL`**; wajib minimal hanya `person` + `employment` + `pay_group` + komponen gaji/rekening.
- **Rehire**: *reuse* `person`, buat **`employment` baru**, reaktivasi `user_account` dengan isolasi riwayat slip gaji per `employment`.
- **Mutasi Lintas PT (*Group*)**: terminasi `employment` lama (tutup pajak/bukti potong) + buat `employment` baru di PT tujuan, dengan opsi *carry-over* masa kerja/sisa cuti.
- **`ess` Multi-Employment Switcher**: bila `person` memiliki **>1 `employment` aktif** dalam 1 `tenant`, tampilkan *company/employment switcher* di `ess` (disembunyikan bila hanya 1).
- **Status *Bench / Idle* (*Outsourcing*)**: bila `assignment` klien berakhir sementara kontrak aktif, status menjadi **`BENCH`** (gaji pokok jalan, tunjangan klien berhenti). Pindah klien di tengah bulan mendukung *split* rekap absensi/biaya per `work_company_id`.
- **Multi-`site` & Pelaporan Pajak per `site`/Kota (Disepakati — `P-23`)**: 1 `company` mendukung banyak **`site`** (kantor pusat/cabang/toko/lokasi kerja, menyimpan `is_head_office`, kota, `timezone` IANA, dan referensi UMK bila relevan). Lokasi pelaporan pajak dipisahkan ke entitas **`tax_office`** (`kpp_code`, `kpp_name`, `npwp_branch`, **`nitku`**) sehingga beberapa `site` di 1 kota dapat berbagi 1 `tax_office`, sementara `site` di kota lain dapat melapor ke KPP berbeda dari Kantor Pusat (default mengikuti Kantor Pusat bila tidak di-override). Pemilih `site` disembunyikan di UI bila `company` hanya memiliki 1 `site`.

---

## 2. Daftar Modul per Sub-Project

### 2.1 `hrms`
1. `employee` — Manajemen karyawan (profil, status kerja, hubungan kerja, kontak darurat, dokumen sensitif di RustFS).
2. `onboarding` — Onboarding checklist karyawan baru (tugas pra-masuk, verifikasi dokumen, penugasan aset/akses).
3. `master-policy` — Master kalender kerja, hari libur, kebijakan perusahaan, aturan cuti, aturan absensi/toleransi, parameter payroll.
4. `shift` — Definisi shift (termasuk shift lintas hari), jadwal kerja, penugasan shift & rotasi.
5. `attendance` — Data absensi mentah & hasil rekonsiliasi (clock-in/out, keterlambatan, pulang cepat, lembur satu pintu `P-15`, koreksi absensi).
6. `leave` — Manajemen cuti & izin, `leave_type` dinamis, *reserve* saldo, accrual, carry-forward/expire, dan cuti *advance* (`H-02`).
7. `career` — Riwayat karier, promosi, demosi, perubahan status kepegawaian.
8. `mutation` — Mutasi unit/lokasi/jabatan/atasan dengan tanggal efektif.
9. `disciplinary` — Surat Peringatan (skema level & dampak *configurable* `P-10`), masa berlaku, dan dampaknya.
10. `exit-clearance` — Proses resign/terminasi, checklist clearance lintas departemen, pemblokiran penyelesaian/final payroll jika belum clear.
11. `compensation-benefit` — Kompensasi & benefit dasar (gaji pokok, tunjangan tetap/tidak tetap, potongan dasar).
12. `payroll` — Siklus payroll, kalkulasi, lock period, idempotency eksekusi, finalisasi, penerbitan slip gaji (`P-16`), penyesuaian/rapel (`P-17`).
13. `audit-versioning` — Audit log perubahan sensitif & riwayat versi data master/transaksi/kebijakan.

### 2.2 `ess`
1. `leave-permission` — Pengajuan cuti & izin (termasuk izin telat & pulang cepat), lampiran, pembatalan/penarikan pengajuan.
2. `overtime` — Pengajuan lembur karyawan (*feature toggle* mengikuti `P-15`, menulis ke `overtime_entry` dengan `source = WORKFLOW`).
3. `approval` — Daftar & aksi approval (`Approve` / `Minta Revisi` [`REQUEST_REVISION` → status `NEED_REVISION`] / `Reject`), tracking SLA & riwayat.
4. `approval-delegation` — Pengaturan delegasi approval sementara (periode aktif, cakupan tipe pengajuan, pembatalan).
5. `exit-clearance-signoff` — Verifikasi/sign-off item checklist `exit-clearance` khusus bagi **Atasan Langsung** / `CLIENT_SUPERVISOR` tanpa perlu akses back-office `hrms` (`P-11`, `H-04`).
6. `attendance` — Absensi mandiri (clock-in/out, validasi lokasi/selfie/perangkat `[TBD / PERLU DISKUSI]`) dan riwayat harian.
7. `leave-balance-summary` — Informasi saldo cuti & rekap kehadiran karyawan.
8. `payslip` — Akses lihat/unduh slip gaji periode terpublikasi (dengan proteksi akses dokumen).
9. `notification-announcement` — Notifikasi transaksi (status pengajuan, pengingat SLA, delegasi) & pengumuman perusahaan.

### 2.3 `openapi`
> Catatan path: mengikuti pola direktori yang sudah ada (`docs/hrms/{modules,qa}` dan `docs/ess/{modules,qa}`), fase `openapi` menggunakan `docs/openapi/{modules,qa}` (`L-02`).

1. `integration-gateway` — Autentikasi client eksternal, routing versi API, rate limit, dan logging integrasi.
2. `data-contracts` — Spesifikasi kontrak data/DTO/event bersama yang disepakati dengan `hrms` & `ess`.
3. `inbound-webhook` — Penerimaan event/callback dari sistem eksternal (dengan idempotency & signature verification).
4. `outbound-sync` — Pengiriman event/data ke sistem eksternal (retry *exponential backoff* → `DEAD_LETTER` + alert + *manual replay* — `P-18`).

---

## 3. Template Standar Dokumen per Modul

Setiap modul di atas wajib memiliki **1 dokumen spesifikasi modul** dan **1 dokumen skenario QA** yang terpisah mengikuti pola folder yang sudah ada:
- Spesifikasi modul: `docs/<sub-project>/modules/<kode-modul>.md`
- Skenario QA modul: `docs/<sub-project>/qa/<kode-modul>-test.md`

### Template Wajib `docs/<sub-project>/modules/<kode-modul>.md`

```markdown
# Modul: <Nama Modul> (`<sub-project>/<kode-modul>`)

- **Status**: Draft / Review / Disepakati
- **Versi Cakupan**: v1 / Fase Berikutnya
- **Pemilik Bisnis**: [TBD / PERLU DISKUSI]
- **Tanggal Pembaruan**: YYYY-MM-DD

## 1. Tujuan & Ruang Lingkup
- Tujuan bisnis modul.
- Yang termasuk (in-scope) dan tidak termasuk (out-of-scope) pada v1.

## 2. Aktor, Peran & Hak Akses (RBAC)
- Matriks peran (mis. Karyawan, Atasan Langsung, Delegasi, HR Admin, Payroll Officer, Auditor, API Client).
- Batasan cakupan data (own data / direct reports / unit / seluruh perusahaan).

## 3. Aturan Bisnis & Validasi
- Aturan bernomor (BR-01, BR-02, ...) yang dapat dirujuk langsung oleh QA dan developer.
- Validasi wajib, state machine/transisi status, serta pengecualian resmi.
- Item belum final ditandai `[TBD / PERLU DISKUSI]`.

## 4. Data Utama, Dokumen, Penghapusan & Audit
- Entitas bisnis utama & field sensitif/PII.
- Dokumen terkait (disimpan di RustFS, jika ada) & aturan retensi.
- **Kebijakan penghapusan data** per entitas (beserta dampaknya ke file di RustFS dan batasan transaksi / periode `LOCKED`/`PAID`):
  - `HARD_DELETE` — hanya untuk data sementara/`DRAFT` yang belum direferensikan transaksi lain.
  - `SOFT_DELETE` — menyimpan `deleted_at`, `deleted_by`, dan `delete_reason` untuk kebutuhan pemulihan/audit.
  - `NON_AKTIF` — untuk master yang sudah dipakai transaksi.
  - `IMMUTABLE` — tidak boleh dihapus (mis. `audit_log`, payroll `PAID`/`CLOSED`, histori resmi).
- Aksi yang wajib masuk audit log / versioning (termasuk alasan hapus/non-aktif).

## 5. Idempotency, Lock Period & Konkurensi
- Operasi yang wajib idempotent dan kunci keunikannya.
- Dampak bila periode berstatus LOCKED/CLOSED.

## 6. Dampak Lintas Sub-Project & Kontrak Data
- Interaksi dengan modul lain di `hrms`, `ess`, dan/atau kontrak DTO/event `openapi`.
- Event yang diproduksi/dikonsumsi.

## 7. Pertanyaan Terbuka
- Daftar `[TBD / PERLU DISKUSI]` khusus modul ini.
```

---

## 4. Kebijakan Bisnis Inti & Dampak Lintas Sub-Project

### 4.1 Absensi & Shift Lintas Hari
- **Definisi**: Shift yang waktu mulainya pada hari H dan waktu selesainya melewati pukul 00:00 pada hari H+1 (contoh: 22:00–06:00).
- **Aturan inti**:
  - Setiap catatan kehadiran wajib terikat pada **tanggal kerja shift** (tanggal mulai shift / *shift work date*), bukan semata tanggal kalender timestamp clock-out.
  - **Konfigurasi toleransi & batas waktu (Disepakati — `P-20`)**: **configurable hierarkis** (global `tenant` → override `company`/`shift`) di `master-policy`. Nilai default awal: jendela clock-in **60 menit** sebelum shift, batas akhir clock-out **120 menit** setelah shift, toleransi telat **10 menit**, toleransi pulang cepat **0 menit**, dan batas pengajuan koreksi lupa tap **3 hari kerja** (tetap ditolak pada periode `LOCKED`/`CLOSED`).
  - **Smart default `IN` / `OUT` + explicit override (Disepakati — `P-20`)**: saat membuka absensi di `ess`, sistem menampilkan **rekomendasi arah default (`IN` atau `OUT`)** berdasarkan sesi `IN` terbuka & jadwal shift aktif beserta konteks singkat (mis. nama shift & jam `IN`). Jika tidak sesuai (terutama pada shift *irregular* / lintas hari atau lupa `OUT`), user dapat **mengganti arah secara eksplisit** melalui kontrol sekunder dengan **dialog konfirmasi singkat**. Backend `hrms` menyimpan `direction`, `suggested_direction`, serta flag `is_direction_overridden` (+ alasan opsional/wajib sesuai `master-policy`) untuk audit/rekonsiliasi dan tetap memakai `Idempotency-Key`.
  - **Metode validasi absensi `ess` (`[TBD / PERLU DISKUSI]` — dirinci di modul `attendance`)**:
    - **Geofencing**: mendukung assignment **1 lokasi**, **multi-lokasi**, atau **bebas/remote**, termasuk strategi mitigasi **Fake GPS** di browser mobile web.
    - **Scan QR**: untuk absensi wajib di lokasi (mis. SPG toko), termasuk kebutuhan tampilan **layar QR / Kiosk Display** (*dynamic rotating QR token*) & opsi verifikasi berlapis.
    - **Clock-IN/OUT Istirahat (`BREAK_OUT`/`BREAK_IN`)**: *configurable hierarkis* (`tenant` → `company` → `shift`) dengan mode **`NONE`** *(default)*, **`LOG_ONLY`** *(hanya histori/flag)*, **`DEDUCT_EXCESS`** *(potong kelebihan durasi istirahat)*, atau **`DEDUCT_ACTUAL`** *(jam bersih = `OUT - IN - istirahat`)*; termasuk *edge case* lupa `BREAK_IN`, istirahat >1×/shift, dan istirahat lintas tengah malam.
  - Pengajuan izin telat/pulang cepat/cuti pada shift lintas hari dihitung terhadap jadwal shift aktif dan kalender hari libur yang berlaku.
  - **Edge case absensi & shift lintas hari (Disepakati — `H-03`)**:
    - ***Max open session threshold***: bila melewati `shift_end + out_window` tanpa tap `OUT`, sesi otomatis ditandai **`MISSING_OUT`** agar *smart default* shift berikutnya kembali ke **`IN`**.
    - **Makna toleransi telat (`grace period`)**: *configurable hierarkis* (`tenant` → `company` → `shift`) — **`FULL`** *(default: lewat grace dihitung penuh sejak jadwal mulai)* atau **`EXCESS_ONLY`** *(dihitung selisih setelah grace)*.
    - **Shift lintas hari menyeberangi hari libur**: default v1 memakai **`BY_SHIFT_WORK_DATE`** (status kerja/libur mengacu tanggal mulai shift).
    - **Lupa `BREAK_IN` sebelum `OUT`**: `OUT` tetap diizinkan (tidak memblokir karyawan pulang); istirahat ditutup otomatis sebagai **`MISSING_BREAK_IN`** + flag peringatan ke HR.
    - **Split / double shift**: skema `shift_assignment` memakai PK `id` (bukan *unique* mutlak `(employment_id, work_date)`) dengan validasi anti-overlap rentang jam; UI v1 tetap fokus pada 1 shift/hari.
- **Dampak lintas sub-project**:
  - `hrms` (`shift`, `attendance`, `master-policy`, `payroll`) menentukan jadwal efektif, perhitungan menit telat/pulang cepat, dan dampaknya ke payroll.
  - `ess` (`attendance`, `leave-permission`, `leave-balance-summary`) wajib menampilkan shift kerja yang benar pada pergantian tanggal dan menghitung durasi izin/cuti secara konsisten dengan `hrms`.
  - `openapi` (bila menerima log dari mesin absensi eksternal) harus mengirim timestamp beserta zona waktu/UTC dan device identifier agar pencocokan shift tidak meleset.

### 4.2 Overlap Pengajuan & SLA Approval
- **Aturan overlap**:
  - Sistem wajib mencegah pengajuan ganda/tumpang tindih (overlap) untuk karyawan yang sama pada rentang tanggal/jam yang beririsan untuk jenis pengajuan yang saling bertentangan (mis. dua cuti di hari yang sama, atau cuti penuh bertabrakan dengan izin telat/pulang cepat).
  - **Status yang memblokir overlap (Disepakati — `P-03`)**: `PENDING`, `APPROVED`, dan `NEED_REVISION` **memblokir** pengajuan lain yang beririsan. `DRAFT`, `REJECTED`, dan `CANCELLED`/`WITHDRAWN` **tidak** memblokir.
  - **Alur revisi (Disepakati — `P-03`)**: fitur `request revision` (`NEED_REVISION`) termasuk cakupan v1; pengajuan tetap mengunci tanggal/jam sampai direvisi & diajukan ulang atau dibatalkan oleh pemohon.
  - **Matriks kompatibilitas jenis izin (Disepakati — `P-04`)** — *mengacu pada tanggal kerja shift; cuti setengah hari (awal/akhir shift) masuk cakupan v1*:
    - Cuti penuh / sakit / izin tidak masuk **menolak** semua pengajuan lain di hari kerja yang sama.
    - **Izin telat + izin pulang cepat**: **diizinkan** (selama rentang jam tidak melampaui durasi shift).
    - Duplikat tipe sama (telat + telat, atau pulang cepat + pulang cepat): **ditolak**.
    - Cuti ½ hari (awal shift) + izin pulang cepat: **diizinkan**; cuti ½ hari (akhir shift) + izin telat: **diizinkan**.
    - Cuti ½ hari (awal shift) + izin telat, atau cuti ½ hari (akhir shift) + izin pulang cepat: **ditolak**.
- **Aturan Dasar Modul `leave` (Disepakati — `H-02`)**:
  - **Kategori perilaku & `leave_type` dinamis**: 4 kategori perilaku tetap di sistem (`QUOTA_PAID`, `NON_QUOTA_PAID`, `SICK`, `UNPAID`), sedangkan **jenis/nama cuti (`leave_type`) dinamis di DB** (HR bebas tambah/ubah/`NON_AKTIF`) lengkap dengan aturan masing-masing (kuota/accrual `LUMP_SUM`/`MONTHLY`/`ANNIVERSARY`, *carry-forward* & bulan hangus, wajib lampiran, boleh ½ hari, max hari per pengajuan, basis `BY_SHIFT_SCHEDULE` vs `CALENDAR_DAYS`).
  - ***Reserve* saldo saat `SUBMIT` (`PENDING`)**: `available = entitled - used - reserved` memakai tipe **`NUMERIC(5,2)`** (mendukung `0.5` hari), dilindungi `SELECT ... FOR UPDATE` + DB `CHECK` constraint. `APPROVED` memindahkan `reserved → used`; `REJECTED`/`CANCELLED` melepas `reserved`.
  - **Cuti ½ hari**: paruh awal/akhir shift ditentukan dari titik tengah jam kerja bersih shift; dampak ke tunjangan harian/uang makan mengikuti pengaturan per komponen di master komponen payroll (`P-15`).
  - **Cuti *advance* (saldo negatif)**: *configurable* per `leave_type` via `allow_negative_balance` (default `false`) + `max_negative_days` (wajib terbatas), badge **`ADVANCE_LEAVE`**, *toggle* opsional approval tambahan (HR/Dept Head), pelunasan otomatis via *offset* accrual berikutnya, serta peringatan potongan/waive saat `exit-clearance` / *final payroll* (`P-11`).
  - **Pembatalan cuti `APPROVED`**: sebelum hari-H & belum `LOCKED` melalui pengajuan batal cuti (default butuh approval atasan → saldo `used` kembali); sesudah hari-H hanya HR Admin (alasan + audit); jika periode `LOCKED`/`PAID` ditolak (`P-08`).
- **Aturan SLA Approval**:
  - **Durasi SLA & backdate (Disepakati — `P-05`)**:
    - SLA *configurable* per jenis pengajuan di `master-policy` (basis **hari kerja**; satuan **jam** untuk izin mendadak seperti telat/pulang cepat).
    - Jika tanggal cutoff/lock payroll lebih dekat daripada sisa SLA, maka batas akhir approval efektif mengikuti **cutoff payroll**.
    - **Backdate**: SLA dihitung dari waktu submit (`submitted_at`), bukan tanggal kejadian (`work_date`). Batas maksimal hari backdate *configurable* di `master-policy`; pengecualian darurat hanya oleh HR Admin (wajib alasan, lampiran, dan audit log). Pengajuan backdate tetap ditolak mutlak pada periode `LOCKED`/`CLOSED` dan wajib diberi penanda/badge `BACKDATE` pada `ess` & `hrms`.
  - **Aksi saat SLA terlampaui (Disepakati — `P-06`)**: gunakan alur bertahap **Reminder → Eskalasi** (tanpa *auto-approve* / *auto-reject* sebagai default). Saat SLA terlewati, item ditandai `OVERDUE`, reminder dikirim ulang, dan eskalasi diarahkan ke penerima yang **configurable via checklist/selection** di `master-policy` (mis. atasan 1 tingkat di atasnya, HR Admin, atau keduanya). Menjelang cutoff payroll, seluruh item `PENDING` muncul di daftar prioritas HR/Payroll.
  - **Delegasi approval (Disepakati — `P-07`)**: delegasi hanya berlaku pada rentang tanggal aktif dan tipe pengajuan yang didelegasikan; aksi yang dilakukan delegasi wajib menyimpan identitas **approver aktual (`acted_by`)** sekaligus **pemberi delegasi (`delegated_from`)**. Aturan lintas level/departemen/company dan batas maksimal durasi (default 30 hari) **configurable di `master-policy`**, dengan batas keras tetap dalam 1 `tenant` & sesuai cakupan `company`/klien yang diizinkan. Saat delegasi berakhir, item `PENDING` **otomatis kembali ke approver asli**. Pembatalan lebih awal dapat dilakukan oleh pemberi delegasi atau HR Admin (tercatat di audit log).
  - **Hard rules pengaman**: pencegahan *self-approval*, *self-delegation*, *circular delegation* (`A → B → A`), dan larangan delegasi ke karyawan **non-aktif / sedang proses exit** wajib ditegakkan.
  - **Edge case workflow approval (Disepakati — `H-05`)**:
    - **Batas waktu `NEED_REVISION`**: *configurable* (default **3 hari kerja** atau otomatis **`EXPIRED`/`CANCELLED`** saat melewati `attendance_cutoff`), agar tanggal & saldo yang di-*reserve* kembali terbuka.
    - **Larangan *transitive / chain delegation***: jika `A → B` lalu `B → C`, **`C` tidak mewarisi** antrian delegasi milik `A` (antrian `A` tetap kembali ke `A` atau naik ke jalur eskalasi).
    - **Hak penerima eskalasi `OVERDUE` (`P-06`)**: *configurable* per `tenant`/`company` — **`NOTIFY_ONLY`** atau **`ACTIONABLE_APPROVE`** *(default: boleh `Approve`/`Reject`/`Minta Revisi`, tercatat `acted_by` + `escalated_from`)*.
    - **Multi-level approval**: siapkan dukungan **`1–3` level approval *configurable*** per jenis pengajuan di `master-policy`.
- **Dampak lintas sub-project**:
  - `ess` (`leave-permission`, `approval`, `approval-delegation`, `notification-announcement`) menjalankan interaksi pengajuan, approval, delegasi, dan notifikasi SLA.
  - `hrms` (`master-policy`, `leave`, `attendance`, `audit-versioning`) menjadi sumber aturan SLA, validasi overlap final, saldo cuti, dan pencatatan audit.
  - `openapi` (jika meneruskan notifikasi/approval dari channel eksternal) wajib mematuhi kontrak status, SLA, dan idempotency approval.

### 4.3 Tanggal Efektif Mutasi & Surat Peringatan (SP)
- **Aturan inti**:
  - Setiap perubahan mutasi (unit, jabatan, lokasi, atasan, komponen gaji) dan SP memiliki `effective_date` eksplisit yang dapat bersifat **berlaku sekarang**, **masa depan (scheduled)**, atau **berlaku mundur (retroaktif)**.
  - Perubahan yang dijadwalkan di masa depan tidak boleh memengaruhi transaksi aktif sebelum `effective_date` tercapai.
  - **Perubahan retroaktif (Disepakati — `P-08`)**:
    - **Periode `LOCKED` (belum `PAID`)**: ditolak secara default, tetapi dapat diproses melalui prosedur **`REOPEN` resmi** (wajib alasan & audit log; mekanisme otorisasi/approval `REOPEN` **configurable** per `tenant`/`company` — mis. *dual approval* atau peran tunggal berwenang agar fleksibel termasuk untuk skenario *konsultan payroll*).
    - **Periode `PAID` / `CLOSED` (sudah dibayar)**: **dilarang `REOPEN`** dan dilarang mengubah angka histori. Mutasi tetap mencatat `effective_date` asli, dan selisih finansial diproses sebagai **penyesuaian / rapel di periode berikutnya**.
    - **SP retroaktif**: boleh dicatat dengan `effective_date` & tanggal terbit yang jelas selama tidak mengubah payroll `PAID` (dampak finansial ke periode `PAID` tetap lewat penyesuaian periode berikutnya).
  - **Dampak & skema SP aktif (Disepakati — `P-10`)**: skema level SP (mis. SP1/SP2/SP3/Teguran Tertulis), masa berlaku, dan efeknya terhadap promosi/bonus/mutasi/kenaikan gaji **configurable per `tenant`/`company` di `master-policy`** dengan mode **`NONE`**, **`WARN`** (wajib **alasan + audit log**, dengan *toggle* opsional wajib approval peran khusus), atau **`BLOCK`**. Saat masa berlaku habis, SP otomatis berstatus `EXPIRED` (riwayat tetap tersimpan permanen). Pada skenario *outsourcing*, SP resmi diterbitkan oleh **`employer_company_id`**.
  - **Pengajuan `PENDING` saat mutasi atasan (Disepakati — `P-09`)**: sebelum `effective_date`, mutasi masa depan tidak mengubah routing approval. Saat `effective_date` tercapai, default-nya pengajuan `PENDING` **otomatis dialihkan ke atasan baru** (termasuk saat pindah *assignment* klien pada skenario *outsourcing*) disertai notifikasi & audit log; opsi di `master-policy` dapat diatur ke `TETAP_DI_ATASAN_LAMA` untuk item dengan `work_date` sebelum tanggal mutasi. Jika atasan sendiri dimutasi/keluar, seluruh antrian `PENDING`-nya dialihkan ke pengganti / atasan 1 tingkat di atasnya / HR Admin.
- **Dampak lintas sub-project**:
  - `hrms` (`career`, `mutation`, `disciplinary`, `compensation-benefit`, `payroll`, `audit-versioning`) menjaga histori versi data berdasarkan `effective_date`.
  - `ess` (`approval`, `notification-announcement`, `leave-permission`) wajib memakai struktur atasan yang efektif saat routing approval dan menampilkan status terbaru kepada karyawan.
  - `openapi` yang menyinkronkan struktur organisasi/master karyawan wajib menggunakan `effective_date` dalam kontrak DTO/event agar tidak menimpa histori.

### 4.4 Blokir Exit Clearance
- **Aturan inti**:
  - **Template checklist & sifat blokir (Disepakati — `P-11`)**: daftar unit/departemen wajib menggunakan **template checklist configurable per `tenant`/`company`** di `master-policy` (contoh default: Atasan Langsung, IT, GA/Aset, Finance, HR; termasuk opsi checklist **Perusahaan Klien** pada skenario *outsourcing*). Selama masih ada item wajib berstatus `OPEN`/`PENDING`/`REJECTED`, sistem menerapkan **`HARD_BLOCK`** secara default terhadap penutupan offboarding dan finalisasi *final payroll*, disertai **opsi *override* darurat yang configurable** (aktif/nonaktif, hanya peran khusus, wajib alasan + audit log permanen). Modul dapat dimatikan via *feature toggle* pada mode *Payroll Only*.
  - **Akses `ess` & slip gaji pasca exit (Disepakati — `P-12`)**: akses operasional `ess` dicabut otomatis setelah hari terakhir kerja (atau seketika untuk terminasi mendadak oleh HR Admin) disertai *instant session revocation* di Redis (`P-02`). Akses slip gaji historis & bukti potong pajak pasca exit **configurable per `tenant`/`company`**: mode *read-only* berbatas waktu (**default 90 hari**, configurable) atau cabut total/kirim via email pribadi terverifikasi. Pada skenario *group/outsourcing*, jika `person` masih aktif di `employment`/`assignment` lain dalam `tenant` yang sama, yang dicabut hanya akses ke `company`/klien yang berakhir.
- **Dampak lintas sub-project**:
  - `hrms` (`exit-clearance`, `employee`, `payroll`, `audit-versioning`) menegakkan status clearance dan syarat final payroll.
  - `ess` (`payslip`, `leave-permission`, `approval`, `approval-delegation`) wajib mematikan pengajuan baru dan menangani pencabutan akses/pengalihan approval pending saat karyawan keluar.
  - `openapi` dapat menerima/mengirim event status exit untuk menonaktifkan akun di sistem eksternal terkait `[TBD / PERLU DISKUSI]`.

### 4.5 Lock Period & Idempotency Payroll
- **Lock Period (`payroll_period` vs `payroll_run` — `C-04`)**:
  - Pisahkan tegas dua entitas agar `off-cycle / supplemental run` (`P-17`) dapat berjalan rapi:
    - **`payroll_period`**: `OPEN` → `CUT_OFF` → `LOCKED` → `CLOSED`.
    - **`payroll_run`** (`run_type`: `REGULAR` / `OFF_CYCLE`): `DRAFT` → `CALCULATED` → `LOCKED` → `PAID` → `CLOSED`.
  - Saat periode berstatus `LOCKED`/`CLOSED`, seluruh data sumber yang memengaruhi kalkulasi periode tersebut (absensi, izin/cuti, shift, lembur, komponen kompensasi, mutasi efektif dalam periode) **dikunci** dan tidak dapat dimutasi tanpa prosedur `REOPEN` resmi (`P-08`) yang tercatat lengkap di audit log. Saat `CALCULATED`/`LOCKED`, backend menyimpan ***immutable calculation snapshot*** sehingga perubahan master data tidak mengubah histori payroll.
  - **Jadwal cutoff & tanggal bayar (Disepakati — `P-13`)**: **configurable hierarkis** (**aturan global `tenant` → override di `company` / `pay_group`**; jika tidak diatur di level `company`, otomatis mengikuti aturan global). Memisahkan `attendance_cutoff` dan `pay_period` (nilai default awal: bulanan, cutoff absensi tgl **20**, bayar tgl **25**; skema tetap siap untuk frekuensi mingguan/2-mingguan). Jika `pay_date` jatuh di hari libur/akhir pekan, default **dimajukan ke hari kerja sebelumnya** (configurable).
  - **Prorata & pembulatan (Disepakati — `P-14`)**: **configurable hierarkis** (global `tenant` → override `company`/`pay_group`). Prorata mendukung `WORKING_DAYS`, `CALENDAR_DAYS`, `FIXED_30_DAYS`, dan `FIXED_DIVISOR` (mis. 21/25), termasuk *split* segmen otomatis untuk perubahan gaji di tengah periode. Perhitungan menggunakan `BigDecimal` (presisi antara 4–6 desimal, `RoundingMode.HALF_UP`); pembulatan akhir default **0 desimal / Rupiah penuh (`HALF_UP`)** dengan opsi kelipatan (mis. Rp 100 / Rp 1.000).
  - **Komponen payroll & lembur satu pintu (Disepakati — `P-15`)**: gunakan **master komponen dinamis** (Pendapatan Tetap, Pendapatan Tidak Tetap/Variabel, Potongan Wajib/Regulasi seperti PPh 21 *gross/nett/gross-up* & BPJS Kes/TK, serta Potongan Lainnya) dengan dukungan **import/rekap** variabel untuk mode *Payroll Only*. Data lembur memakai satu kontrak **`overtime_entry`** dengan `source` = **`WORKFLOW` / `UPLOAD` / `MANUAL`** (*feature toggle* per `tenant`/`company`/`pay_group`); pada mode *hybrid*, konflik tanggal & karyawan sama wajib dicegah dari penjumlahan ganda atau *overwrite* diam-diam.
- **Idempotency Payroll**:
  - Proses generate/hitung ulang payroll, approval/lock, finalisasi/posting, dan penerbitan slip gaji wajib bersifat **idempotent** per kombinasi `(entitas/perusahaan, periode, jenis run/batch)` sehingga klik ganda atau retry sistem tidak pernah menghasilkan duplikasi transaksi gaji, duplikasi slip, atau duplikasi potongan.
  - **Rilis slip gaji (Disepakati — `P-16`)**: mode rilis slip ke `ess` **configurable hierarkis** (global `tenant` → override `company`/`pay_group`), default **Manual `PUBLISH` setelah `PAID`** (+ opsi jadwal rilis), dengan opsi otomatis saat `PAID`/`CLOSED`. **Hard rule**: slip dari payroll berstatus `DRAFT`/`CALCULATED`/`LOCKED` dilarang tampil di `ess`. Setiap aksi rilis/penarikan slip wajib idempotent & masuk audit log. Mendukung **export batch PDF privat di RustFS** untuk kebutuhan mode *Payroll Only* / tanpa `ess`.
  - **Rapel / koreksi pasca `PAID` (Disepakati — `P-17`)**: selisih setelah periode `PAID`/`CLOSED` wajib diproses lewat **`payroll_adjustment`** (menyimpan `reference_period`, komponen terkait, alasan wajib, otorisasi *configurable* seperti `P-08`, dan audit log) serta tampil sebagai **baris terpisah** di slip gaji. Default masuk **periode payroll berikutnya**, dengan opsi **`off-cycle / supplemental run`** untuk kasus mendesak. Perlakuan pajak/BPJS mengikuti atribut komponen asal (`P-15`).
  - **Regulasi Pajak PPh 21 & Kategori Pegawai (Disepakati — `C-05`)**:
    - **Januari–November (bukan masa pajak terakhir)**: wajib menggunakan skema **TER bulanan** (agregasi bruto bulanan: gaji, bonus, THR, lembur, dan `OFF_CYCLE`/rapel yang diterima di bulan tersebut ikut dijumlahkan sehingga persentase TER dapat ikut naik).
    - **Desember / masa pajak terakhir (termasuk resign)**: hitung PPh 21 setahun dengan **tarif progresif Pasal 17 (5%–35%)** atas PKP (setelah dikurangi biaya jabatan/pensiun, iuran pensiun, zakat/sumbangan wajib melalui pemberi kerja, dan PTKP), lalu **dikurangi total PPh 21 yang sudah dipotong pada masa pajak sebelumnya (Januari–November)**.
    - **Metode pajak**: wajib mendukung **`GROSS`**, **`NETT`**, **`GROSS_UP`**, dan **`MIX` (campuran per komponen/per karyawan)**.
    - **Kategori pegawai khusus**: wajib mendukung kategori pajak selain pegawai tetap (daftar kategori detail v1 `[TBD / PERLU DISKUSI]` saat desain modul `payroll`).
    - **Parameter ber-`effective_date` & isolasi class**: tabel tarif `TER A/B/C`, `PTKP`, lapisan Pasal 17, biaya jabatan, dan *cap* upah BPJS Kes/JP disimpan di DB ber-`effective_date` dan dihitung dalam class kalkulator pajak terpisah (`hris.hrms.payroll.tax` di [`GEMINI.md`](../GEMINI.md)). Saat `CALCULATED`/`LOCKED`, **`site_id` dan `tax_office_id` ikut di-*snapshot*** (`P-23`) agar pindah cabang/kota tidak mengubah histori pelaporan pajak; export pajak mendukung pengelompokan per `tax_office_id` (KPP/NITKU) maupun konsolidasi per `company`.
- **Dampak lintas sub-project**:
  - `hrms` (`payroll`, `attendance`, `leave`, `compensation-benefit`, `mutation`, `exit-clearance`, `audit-versioning`) menjadi otoritas tunggal status periode dan kalkulasi payroll.
  - `ess` (`payslip`, `leave-permission`, `attendance`) menolak pengajuan/koreksi pada periode terkunci dan hanya menampilkan slip gaji yang sudah dirilis.
  - `openapi` (mis. integrasi bank/ERP/akuntansi) wajib membawa idempotency key per batch payroll agar pengiriman ulang tidak menyebabkan transfer atau jurnal ganda.

### 4.6 Kebijakan Notifikasi & Email *(Disepakati)*
- **Saluran utama**: *in-app notification* di `ess` & `hrms`.
- **Email sekunder (*configurable hierarkis*: `tenant` → `company`)**: hanya diaktifkan per jenis event di `master-policy` (mis. aktivasi/reset password/MFA/login mencurigakan, reminder & eskalasi `OVERDUE` `P-06`, hasil akhir pengajuan, rilis slip gaji `P-16`, pengiriman eks-karyawan mode email `P-12`, dan pengumuman penting ber-*rate limit*).
- **Privasi isi email**: dilarang memuat data sensitif (nominal gaji, NIK, NPWP, rekening, isi SP, KTP/KK, detail medis) di subject/isi email — gunakan ringkasan netral + *deep link* login. Untuk eks-karyawan mode email (`P-12`), lampiran PDF slip gaji wajib **terproteksi password**.
- **Dampak lintas sub-project**: `hrms` menyimpan & memproses `notification_outbox` secara asinkron (detail teknis di [`GEMINI.md`](../GEMINI.md) bagian 4.5); `ess` menampilkan notifikasi & tujuan *deep link* terautentikasi.

---

## 5. Rencana & Skenario Testing per Modul (QA)

Setiap modul wajib memiliki file `docs/<sub-project>/qa/<kode-modul>-test.md` dengan 4 kategori wajib: **Positif**, **Negatif**, **Edge Case**, dan **Peran/RBAC**. Berikut baseline skenario inti per modul:

### 5.1 Modul `hrms`

| Modul | Positif | Negatif | Edge Case | Peran / RBAC |
| :--- | :--- | :--- | :--- | :--- |
| `employee` | Tambah/ubah karyawan + unggah dokumen KTP/KK/foto ke RustFS dengan valid. | NIK/email duplikat, file melebihi batas atau tipe tidak diizinkan. | Update data di tanggal efektif transisi; dokumen sensitif diakses lewat URL kedaluwarsa. | HR Admin dapat kelola sesuai cakupan; role non-HR ditolak akses dokumen sensitif karyawan lain. |
| `onboarding` | Buat checklist onboarding & selesaikan semua item wajib. | Tandai selesai saat item wajib belum lengkap. | Karyawan batal bergabung sebelum tanggal masuk; perubahan template saat checklist berjalan. | HR/unit terkait hanya dapat update item tanggung jawabnya. |
| `master-policy` | Simpan kalender libur & kebijakan baru dengan tanggal efektif. | Rentang tanggal kebijakan tumpang tindih tidak valid / nilai negatif. | Perubahan kebijakan di tengah periode aktif atau periode `LOCKED`. | Hanya admin kebijakan yang dapat ubah; audit mencatat before/after. |
| `shift` | Buat shift reguler & lintas hari (22:00–06:00) dan assign ke karyawan. | Jam selesai invalid atau assignment ganda di tanggal sama. | Shift melintasi pergantian bulan/tahun/hari libur nasional. | Hanya HR/scheduler yang dapat mengubah jadwal; karyawan hanya baca. |
| `attendance` | Rekam & rekonsiliasi absensi shift reguler & lintas hari. | Clock-out sebelum clock-in; koreksi pada periode `LOCKED`. | Lupa clock-out; multi-tap dalam hitungan detik (idempotency); izin telat/pulang cepat parsial. | HR dapat koreksi sesuai alasan wajib; karyawan tidak dapat koreksi langsung tanpa alur izin. |
| `leave` | Alokasi kuota, pemotongan saldo saat cuti disetujui, pengembalian saat batal resmi. | Pengajuan melebihi saldo; tanggal overlap dengan cuti aktif. | Cuti melintasi tahun/periode expire saldo; approval bersamaan (race condition saldo). | Hanya approver/HR berwenang yang dapat override/adjust saldo (dengan audit). |
| `career` | Catat promosi/demosi/perubahan status kerja & riwayat tampil kronologis. | Tanggal efektif sebelum tanggal bergabung. | Dua perubahan karier pada tanggal efektif yang sama. | Hanya HR berwenang dapat mengubah; riwayat lama tidak dapat dihapus. |
| `mutation` | Mutasi unit/lokasi/atasan dengan tanggal efektif masa depan. | Mutasi retroaktif pada periode `LOCKED`. | Mutasi saat karyawan masih memiliki approval `PENDING` sebagai pemohon atau atasan. | Hanya HR berwenang; akses data karyawan lama/baru mengikuti cakupan unit pasca efektif. |
| `disciplinary` | Terbitkan SP dengan masa berlaku & lampiran dokumen privat. | SP dengan tanggal selesai sebelum tanggal mulai / tanpa alasan. | SP aktif saat karyawan diajukan promosi/mutasi; SP kedaluwarsa otomatis tidak lagi aktif. | Hanya HR/pejabat berwenang yang dapat melihat isi & dokumen SP. |
| `exit-clearance` | Buat exit clearance, lengkapi semua item departemen, tutup proses. | Tutup exit / final payroll saat masih ada item wajib belum clear. | Karyawan membatalkan resign; item clearance ditolak lalu diajukan ulang. | Departemen terkait hanya dapat menutup item miliknya; blokir override tanpa hak khusus. |
| `compensation-benefit` | Atur gaji pokok & tunjangan/potongan dasar dengan tanggal efektif. | Nominal negatif / skala desimal tidak valid. | Perubahan gaji di tengah periode payroll (prorata & *split* segmen `P-14`). | Data kompensasi hanya dapat diakses Payroll/HR tertentu; diblokir untuk role umum. |
| `payroll` | Generate payroll, lock period, finalisasi, terbitkan slip gaji. | Edit absensi/komponen saat periode `LOCKED`; jalankan generate dua kali tanpa beda batch. | Retry request saat timeout (idempotency); karyawan exit belum clear; pembulatan `BigDecimal`. | Hanya Payroll Officer dapat run/lock; reopen butuh otorisasi khusus + audit wajib. |
| `audit-versioning` | Setiap aksi kritikal tercatat lengkap (aktor, timestamp UTC, diff termasking). | Upaya ubah/hapus audit log ditolak. | Aksi oleh delegasi approval menyimpan aktor aktual + pemberi delegasi. | Auditor hanya baca; secret/PII sensitif tidak bocor di log. |

### 5.2 Modul `ess`

| Modul | Positif | Negatif | Edge Case | Peran / RBAC |
| :--- | :--- | :--- | :--- | :--- |
| `leave-permission` | Ajukan cuti, izin telat, dan pulang cepat + lampiran valid. | Pengajuan overlap, saldo kurang, atau tanggal di periode `LOCKED`. | Submit ganda akibat koneksi lambat (idempotency); pengajuan pada shift lintas hari. | Karyawan hanya dapat mengajukan/membatalkan pengajuan miliknya sendiri. |
| `overtime` | Ajukan lembur di luar jam shift (`source = WORKFLOW`). | Bertabrakan dengan jam shift atau periode `LOCKED`. | Lembur pasca shift lintas hari; retry submit (`Idempotency-Key`). | Hanya pemilik data; menu nonaktif bila mode `UPLOAD` saja. |
| `approval` | Atasan menyetujui/menolak/`Minta Revisi` pengajuan sesuai SLA. | Approve pengajuan yang sudah diputuskan / milik bawahan orang lain. | SLA terlampaui saat approver cuti; dua approver/delegasi menekan approve bersamaan. | Cegah self-approval; hanya atasan langsung atau delegasi aktif yang berhak. |
| `approval-delegation` | Atur delegasi approval untuk rentang tanggal & tipe tertentu. | Delegasi ke diri sendiri atau rentang tanggal tidak valid. | *Circular delegation* (`A → B → A`) & *chain* (`A → B → C`); delegasi berakhir saat item pending. | Hanya pemegang wewenang approval (atau admin berwenang) yang dapat mengatur delegasi. |
| `exit-clearance-signoff` | Atasan/`CLIENT_SUPERVISOR` sign-off item `CLEARED`/`REJECTED`. | `REJECTED` tanpa alasan atau coba *override* dari `ess`. | Retry sign-off dengan `Idempotency-Key` sama. | Terbatas pada bawahan/`work_company_id` & `site_id` aktif miliknya. |
| `attendance` | Clock-in/out dari mobile web responsive & lihat status hari ini. | Clock-in di luar ketentuan/perangkat tidak valid `[TBD / PERLU DISKUSI]`. | Shift lintas hari melewati tengah malam; request ganda saat jaringan tidak stabil. | Karyawan hanya dapat melihat & mencatat absensi miliknya sendiri. |
| `leave-balance-summary` | Tampilkan saldo cuti & rekap kehadiran akurat sesuai `hrms`. | Manipulasi parameter `employeeId` untuk mengintip karyawan lain. | Tampilan saat pergantian periode/cutoff atau setelah pembatalan cuti. | Data scoped ketat ke akun login (IDOR protection). |
| `payslip` | Lihat & unduh slip gaji periode yang sudah dirilis. | Akses slip gaji draft/belum rilis atau milik karyawan lain. | Akses slip pasca tanggal exit (*read-only* 90 hari / email PDF berpassword `P-12`); link unduhan kedaluwarsa. | Hanya pemilik slip (atau role berwenang sesuai kebijakan) yang dapat mengunduh. |
| `notification-announcement` | Terima notifikasi status pengajuan, pengingat SLA, dan pengumuman. | Akses pengumuman yang bukan target unit/perannya. | Notifikasi duplikat saat retry event; status dibaca lintas perangkat. | Target penerima sesuai peran/unit; tidak membocorkan detail sensitif di notifikasi umum. |

### 5.3 Modul `openapi`

| Modul | Positif | Negatif | Edge Case | Peran / RBAC |
| :--- | :--- | :--- | :--- | :--- |
| `integration-gateway` | Request eksternal terautentikasi dengan versi API valid berhasil. | API key/token invalid, expired, atau melebihi rate limit. | Versi API deprecated; panggilan langsung dari `hrms`/`ess` dilarang secara arsitektur. | Scope client dibatasi per resource/endpoint (least privilege). |
| `data-contracts` | Payload sesuai skema DTO/event berversi diterima & diproses. | Field wajib hilang, format tanggal/zona waktu salah. | Backward compatibility saat penambahan field opsional versi minor. | Hanya kontrak terotorisasi yang dapat diakses tiap partner client. |
| `inbound-webhook` | Webhook dengan signature valid & idempotency key baru diproses. | Signature invalid atau payload tidak cocok dengan hash idempotency key sama. | Webhook datang berulang/tidak berurutan (*out-of-order*). | Client hanya boleh mengirim webhook ke topik/endpoint yang terdaftar. |
| `outbound-sync` | Event perubahan terkirim ke sistem eksternal dan tercatat ack. | Target eksternal error/timeout ditangani sesuai retry policy. | Duplikasi pengiriman dicegah dengan idempotency key; gagal max retry → `DEAD_LETTER` + alert + *manual replay* (`P-18`). | Kredensial tujuan terisolasi via secret manager; tidak dicatat ke log. |

---

## 6. Pertanyaan Klarifikasi & Status Review

Seluruh **23/23** keputusan awal proyek (**`P-01` s.d. `P-23`**) sudah **disepakati** dan diringkas di **[`docs/pending-decisions.md`](pending-decisions.md)**.

Hasil *final critical review* pra-implementasi dicatat di **[`docs/review-final-blueprint.md`](review-final-blueprint.md)** (`Verdict: CONDITIONAL GO`).
