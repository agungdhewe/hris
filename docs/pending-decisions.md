# Pending Decisions — Daftar Pembahasan Tim HRIS

> Dokumen ini menampung keputusan bisnis, kebijakan, dan aspek teknis yang ditunda untuk dibahas bersama tim.
> Item yang sudah disepakati dipindahkan ke [`GEMINI.md`](../GEMINI.md) atau [`docs/business-rules.md`](business-rules.md).
> **Prioritas pengembangan saat ini**: `hrms` (kerangka utama) → `ess` (pengurangan bottleneck input HR) → `openapi` (fase berikutnya).

---

## 1. Keputusan yang Sudah Disepakati

| ID | Topik | Keputusan Final | Status |
| :--- | :--- | :--- | :--- |
| P-01 | Topologi database `hrms` & `ess` (target 5.000 karyawan) | 1 cluster PostgreSQL 18 (pemisahan schema & DB user least-privilege), `hrms` sebagai *single source of truth*; mutasi/validasi kritikal dari `ess` melalui API internal `hrms`. | **Disepakati** (tercatat di `GEMINI.md`) |
| P-02 | Mekanisme autentikasi & sesi | Stateful session di Redis dengan cookie `HttpOnly` + `Secure` + `SameSite`, namespace & idle timeout terpisah `hrms`/`ess`, CSRF protection, Argon2id, rate limiting login, dan MFA wajib untuk role berprivilese tinggi (`HR Admin`, `Payroll Officer`, `System Admin`). | **Disepakati** (tercatat di `GEMINI.md`) |
| P-03 | Status pengajuan yang memblokir overlap & fitur revisi | **Memblokir**: `PENDING`, `APPROVED`, `NEED_REVISION`. **Tidak memblokir**: `DRAFT`, `REJECTED`, `CANCELLED`/`WITHDRAWN`. Fitur **revisi (`NEED_REVISION`)** wajib ada di v1. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-04 | Matriks kompatibilitas jenis izin & cuti ½ hari | **Cuti setengah hari (awal/akhir shift) masuk v1**. Mengacu pada tanggal kerja shift: cuti penuh/sakit/tidak masuk menolak semua kombinasi; izin telat + pulang cepat boleh (selama jam valid); duplikat tipe sama ditolak; cuti ½ hari awal + pulang cepat boleh, cuti ½ hari akhir + telat boleh; kombinasi paruh shift sama ditolak. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-05 | Durasi SLA approval & aturan backdate | SLA *configurable* per jenis pengajuan di `master-policy`; basis **hari kerja** (jam untuk izin mendadak); batas efektif mengikuti mana yang lebih cepat antara SLA atau **cutoff payroll**. **Backdate**: start SLA dari `submitted_at` (bukan `work_date`), batas hari backdate *configurable* (pengecualian darurat via HR Admin + alasan/lampiran/audit), ditolak jika periode `LOCKED`/`CLOSED`, diberi badge `BACKDATE` di `ess`/`hrms`. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-06 | Aksi saat SLA terlampaui | Alur **Reminder → Eskalasi** (tanpa auto-approve/auto-reject sebagai default). Tandai `OVERDUE`, kirim reminder ulang, dan eskalasi ke penerima yang **configurable via checklist/selection** di `master-policy` (mis. atasan 1 tingkat di atasnya, HR Admin, atau keduanya). Menjelang cutoff payroll, item `PENDING` masuk daftar prioritas HR/Payroll. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-07 | Batasan delegasi approval | Lintas level/departemen/company & batas maksimal durasi (default 30 hari) **configurable di `master-policy`** (hard limit: tetap 1 `tenant` & sesuai cakupan `company`/klien). Item `PENDING` saat delegasi berakhir **otomatis kembali ke approver asli** (`acted_by` + `delegated_from` tetap tercatat untuk aksi sebelumnya). Hard rules: tolak *self-delegation*, *circular delegation*, *self-approval*, dan delegasi ke karyawan **non-aktif / sedang proses exit**. Pembatalan lebih awal oleh pemberi delegasi atau HR Admin (audit log wajib). | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-08 | Mutasi / SP retroaktif di periode `LOCKED` vs `PAID/CLOSED` | **Periode `LOCKED` (belum `PAID`)**: ditolak secara default, tetapi dapat diubah via prosedur **`REOPEN` resmi** (alasan & audit log wajib; aturan approval/otorisasi `REOPEN` **configurable** per `tenant`/`company` agar fleksibel untuk *single company* maupun *konsultan payroll*). **Periode `PAID`/`CLOSED`**: dilarang `REOPEN`/ubah histori; mutasi tetap mencatat `effective_date` asli dan dampak finansial diproses sebagai **penyesuaian/rapel periode berikutnya**. SP retroaktif non-finansial boleh dicatat dengan `effective_date`/tanggal terbit jelas. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-09 | Pengajuan `PENDING` saat mutasi atasan | Default saat `effective_date` tercapai: pengajuan `PENDING` **otomatis dialihkan ke atasan baru** (termasuk pindah *assignment* klien pada *outsourcing*) dengan notifikasi & audit log; *configurable* di `master-policy` (`PINDAH_KE_ATASAN_BARU` default vs `TETAP_DI_ATASAN_LAMA` untuk `work_date` sebelum mutasi). Bila atasan sendiri dimutasi/keluar, seluruh antrian `PENDING` dialihkan ke pengganti / atasan 1 tingkat di atasnya / HR Admin. Sebelum `effective_date`, routing tidak berubah. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-10 | Dampak & skema SP aktif | Skema level SP, masa berlaku, dan dampaknya terhadap promosi/kenaikan gaji/bonus/mutasi **configurable per `tenant`/`company` di `master-policy`** dengan mode **`NONE` / `WARN` / `BLOCK`**. Mode **`WARN`** mewajibkan **alasan + audit log** (dengan *toggle* opsional butuh approval peran khusus). Setelah masa berlaku habis, SP otomatis berstatus `EXPIRED` (riwayat tetap tersimpan). Untuk *outsourcing*, SP resmi diterbitkan oleh `employer_company_id`. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-11 | Daftar wajib & sifat blokir Exit Clearance | Template checklist wajib **configurable per `tenant`/`company`** di `master-policy` (default umum: Atasan, IT, GA/Aset, Finance, HR; opsi **Perusahaan Klien** untuk *outsourcing*). Default **`HARD_BLOCK`** terhadap penutupan exit & finalisasi *final payroll* selama masih ada item wajib belum selesai (`OPEN`/`PENDING`/`REJECTED`). Tersedia **opsi *override* darurat yang configurable** (aktif/nonaktif, hanya peran khusus, wajib alasan + audit log permanen). Modul dapat dimatikan via *feature toggle* untuk mode *Payroll Only*. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-12 | Akses `ess` & slip gaji pasca exit | Akses operasional `ess` **dicabut otomatis setelah hari terakhir kerja** (atau seketika untuk terminasi mendadak oleh HR Admin) + *instant session revocation* di Redis (`P-02`). Akses **slip gaji & dokumen pajak** pasca exit **configurable** per `tenant`/`company`: mode *read-only* berbatas waktu (**default 90 hari**, configurable) atau cabut total/via email pribadi terverifikasi. Untuk *group/outsourcing*, jika `person` masih aktif di `employment`/`assignment` lain, hanya akses `company`/klien yang berakhir yang dicabut. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-13 | Tanggal cutoff vs tanggal bayar payroll | **Configurable hierarkis**: **aturan global (`tenant`) → override `company` / `pay_group`** (bila tidak di-set di level `company`, otomatis mengikuti aturan global). Memisahkan `attendance_cutoff` dan `pay_period` (default awal: bulanan, cutoff absensi tgl **20**, bayar tgl **25**; skema siap mendukung mingguan/2-mingguan). Bila `pay_date` jatuh di hari libur/akhir pekan: default **dimajukan ke hari kerja sebelumnya** (configurable). | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-14 | Formula prorata & pembulatan payroll | **Configurable hierarkis** (global `tenant` → override `company`/`pay_group`). Metode prorata mendukung: `WORKING_DAYS`, `CALENDAR_DAYS`, `FIXED_30_DAYS`, dan `FIXED_DIVISOR` (mis. 21/25), serta *split* segmen otomatis bila ada perubahan gaji di tengah periode. Kalkulasi antara memakai **`BigDecimal` presisi 4–6 desimal (`HALF_UP`)**; pembulatan akhir default **0 desimal / Rupiah penuh (`HALF_UP`)** dengan opsi kelipatan (mis. Rp 100 / Rp 1.000). | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-15 | Komponen payroll & lembur v1 | **Master komponen dinamis** (bukan hardcode): Pendapatan Tetap, Pendapatan Tidak Tetap/Variabel, Potongan Wajib/Regulasi (PPh 21 *gross/nett/gross-up*, BPJS Kes & TK), dan Potongan Lainnya. Mode *Payroll Only* wajib mendukung **import/rekap** variabel. **Lembur**: satu pintu data `overtime_entry` dengan penanda `source` = **`WORKFLOW` / `UPLOAD` / `MANUAL`** (configurable *feature toggle* & mode *hybrid* dengan proteksi anti-duplikasi saat konflik tanggal/karyawan sama). | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-16 | Status rilis slip gaji ke `ess` | **Configurable hierarkis** (global `tenant` → override `company`/`pay_group`). Default: **Manual `PUBLISH` setelah `PAID`** (+ opsi jadwal rilis); opsi alternatif otomatis saat `PAID`/`CLOSED`. **Hard rule**: slip `DRAFT`/`CALCULATED`/`LOCKED` dilarang tampil di `ess`. Rilis/penarikan slip wajib idempotent & masuk audit log. Mendukung **export batch PDF privat di RustFS** untuk kebutuhan *konsultan payroll* / mode tanpa `ess`. | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-17 | Kebijakan rapel / koreksi payroll | Selaras dengan `P-08`: periode `LOCKED` (belum `PAID`) via `REOPEN` resmi; periode `PAID`/`CLOSED` **dilarang ubah histori**, wajib melalui **`payroll_adjustment`** (menyimpan `reference_period`, komponen terkait, alasan wajib, approver *configurable*, audit log, dan tampil sebagai **baris terpisah** di slip gaji). Default disalurkan ke **periode berikutnya**, dengan opsi **`off-cycle / supplemental run`** untuk kasus mendesak. Pajak/BPJS mengikuti atribut komponen asal (`P-15`). | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-19 | Keamanan dokumen RustFS & enkripsi kolom PII | **Selalu aktif (hard floor)**: backend *streaming proxy* terotorisasi (opsional *pre-signed URL* TTL 60–120 dtk), validasi *magic bytes* & batas ukuran upload (foto 2 MB, dokumen 5 MB, import 10 MB — configurable), object key UUID acak + prefix `tenant_id`, TLS, enkripsi disk DB, RBAC, masking PII, audit log. **Configurable runtime** (bukan saat build): malware scan **ClamAV** & enkripsi kolom **AES-256-GCM + `key_version` + *blind index* HMAC** untuk `NIK`/`NPWP`/`nomor rekening` (panduan di [`docs/enkripsi-data.md`](enkripsi-data.md)). | **Disepakati** (tercatat di `GEMINI.md` & `docs/enkripsi-data.md`) |
| P-20 | Default toleransi absensi & arah `IN`/`OUT` | **Configurable hierarkis** (global `tenant` → override `company`/`shift`). Default awal: clock-in **60 mnt** sebelum shift, clock-out **120 mnt** setelah shift, toleransi telat **10 mnt**, toleransi pulang cepat **0 mnt**, koreksi lupa tap **3 hari kerja** (tetap ditolak pada periode `LOCKED`/`CLOSED`). `ess` menampilkan **smart default `IN`/`OUT`** + konteks shift, **kontrol ganti arah eksplisit** dengan dialog konfirmasi, serta menyimpan `suggested_direction` & `is_direction_overridden` (+ alasan opsional/wajib configurable). | **Disepakati** (tercatat di `docs/business-rules.md`) |
| P-21 | Detail prioritas 4 skenario implementasi | Prioritas UI & QA v1: **1 Perusahaan** (+ uji dasar *Payroll Only* standalone) dengan fondasi skema siap *group* & *outsourcing*. *Group* mendukung **1 `employment` maupun >1 `employment`** (konsolidasi pajak/BPJS lintas `company` di fase lanjut). *Billing/invoice* outsourcing **di luar cakupan HRIS v1** (cukup export/rekap per klien). Multi-zona waktu: DB simpan **UTC (`TIMESTAMPTZ`)** + kolom **`timezone` IANA** per `company`/lokasi kerja. | **Disepakati** (tercatat di `GEMINI.md` & `docs/business-rules.md`) |

---

## 2. Overlap, SLA, & Delegasi Approval (Poin 5)

Seluruh keputusan pada bagian ini (`P-03` s.d. `P-07`) sudah **disepakati** dan diringkas di tabel Bagian 1 serta [`docs/business-rules.md`](business-rules.md).

---

## 3. Mutasi/SP Retroaktif & Exit Clearance (Poin 6)

Seluruh keputusan pada bagian ini (`P-08` s.d. `P-12`) sudah **disepakati** dan diringkas di tabel Bagian 1 serta [`docs/business-rules.md`](business-rules.md).

---

## 4. Siklus & Aturan Payroll v1 (Poin 7)

Seluruh keputusan pada bagian ini (`P-13` s.d. `P-17`) sudah **disepakati** dan diringkas di tabel Bagian 1 serta [`docs/business-rules.md`](business-rules.md).

---

## 5. `openapi` (Fase Berikutnya)

- **P-18 — Integrasi `openapi` (Ditunda ke fase berikutnya)**: Prioritas sistem eksternal, autentikasi partner (OAuth2/API key/mTLS), webhook signing, rate limit, dan dead-letter handling.

*(Catatan: `P-19` keamanan dokumen RustFS & enkripsi kolom sudah **disepakati** dan diringkas di Bagian 1 serta [`docs/enkripsi-data.md`](enkripsi-data.md).)*

---

## 6. Detail Konfigurasi Absensi (`P-20`)

Sudah **disepakati** dan diringkas di tabel Bagian 1 serta [`docs/business-rules.md`](business-rules.md).

---

## 7. Detail 4 Skenario Implementasi (`P-21`)

Sudah **disepakati** dan diringkas di tabel Bagian 1 serta [`GEMINI.md`](../GEMINI.md) / [`docs/business-rules.md`](business-rules.md).
