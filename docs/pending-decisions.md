# Pending Decisions — Daftar Pembahasan Tim HRIS

> Dokumen ini menampung keputusan yang masih terbuka / ditunda untuk fase berikutnya.
> Detail implementasi teknis berada di [`GEMINI.md`](../GEMINI.md), sedangkan aturan bisnis & QA berada di [`docs/business-rules.md`](business-rules.md).
> **Prioritas pengembangan saat ini**: `hrms` (kerangka utama) → `ess` (pengurangan bottleneck input HR) → `openapi` (fase berikutnya).

---

## 1. Item Terbuka / Ditunda ke Fase Berikutnya

| ID | Topik | Ringkasan yang Perlu Dibahas | Status |
| :--- | :--- | :--- | :--- |
| **P-18** | Integrasi `openapi` | Prioritas sistem eksternal, autentikasi partner (OAuth2 / API key / mTLS), webhook signing, rate limit, dan *dead-letter handling*. | **Ditunda (Fase 3 — `openapi`)** |

---

## 2. Arsip Keputusan yang Sudah Disepakati (`20/21`)

| ID | Topik | Keputusan Final | Lokasi Utama |
| :--- | :--- | :--- | :--- |
| P-01 | Topologi database `hrms` & `ess` | 1 cluster PostgreSQL 18 (schema & DB user *least-privilege* terpisah, tanpa query lintas schema); `hrms` sebagai *single source of truth*, `ess` memanggil API internal `hrms`. | `GEMINI.md` |
| P-02 | Autentikasi & sesi | Stateful session di Redis + cookie `HttpOnly`/`Secure`/`SameSite`, namespace & idle timeout terpisah `hrms`/`ess`, CSRF protection, Argon2id, rate limiting login, MFA wajib role berprivilese tinggi. | `GEMINI.md` |
| P-03 | Status overlap & fitur revisi | **Memblokir**: `PENDING`, `APPROVED`, `NEED_REVISION`. **Tidak memblokir**: `DRAFT`, `REJECTED`, `CANCELLED`/`WITHDRAWN`. Fitur `request revision` (`NEED_REVISION`) masuk v1. | `business-rules.md` |
| P-04 | Kompatibilitas izin & cuti ½ hari | Cuti ½ hari (awal/akhir shift) masuk v1. Berbasis tanggal kerja shift: cuti penuh/sakit menolak semua kombinasi; telat + pulang cepat boleh; duplikat tipe sama ditolak; paruh shift berbeda boleh, paruh sama ditolak. | `business-rules.md` |
| P-05 | Durasi SLA & aturan backdate | SLA *configurable* per jenis (basis hari kerja; jam untuk izin mendadak); batas efektif mengikuti mana lebih cepat antara SLA atau cutoff payroll. Backdate: start SLA dari `submitted_at`, batas hari *configurable*, ditolak pada `LOCKED`/`CLOSED`, badge `BACKDATE`. | `business-rules.md` |
| P-06 | Aksi saat SLA terlampaui | **Reminder → Eskalasi** (tanpa auto-approve/auto-reject default); badge `OVERDUE`; penerima eskalasi *configurable via checklist/selection*; daftar prioritas `PENDING` menjelang cutoff. | `business-rules.md` |
| P-07 | Batasan delegasi approval | Lintas level/departemen/company & durasi maks (default 30 hari) *configurable* (hard limit: 1 `tenant` & cakupan akses). Item `PENDING` kembali ke approver asli saat berakhir (`acted_by` + `delegated_from` tercatat). Tolak *self-delegation*, *circular*, *self-approval*, dan karyawan non-aktif/exit. | `business-rules.md` |
| P-08 | Mutasi / SP retroaktif | `LOCKED` (belum `PAID`): ditolak default, bisa lewat `REOPEN` resmi (otorisasi *configurable*, alasan + audit wajib). `PAID`/`CLOSED`: dilarang `REOPEN`/ubah histori; selisih finansial lewat penyesuaian/rapel periode berikutnya. | `business-rules.md` |
| P-09 | Pengajuan `PENDING` saat mutasi atasan | Default saat `effective_date`: otomatis pindah ke atasan baru (termasuk pindah klien *outsourcing*) + notifikasi & audit; *configurable* (`TETAP_DI_ATASAN_LAMA` untuk `work_date` lama). Bila atasan keluar/pindah, antrian dialihkan ke pengganti / atasan di atasnya / HR Admin. | `business-rules.md` |
| P-10 | Dampak & skema SP aktif | Skema level, masa berlaku, & efek (`NONE` / `WARN` / `BLOCK`) *configurable* per `tenant`/`company`. `WARN` wajib alasan + audit (+ *toggle* approval khusus). Otomatis `EXPIRED` saat habis (riwayat permanen). *Outsourcing*: diterbitkan `employer_company_id`. | `business-rules.md` |
| P-11 | Exit Clearance | Template checklist wajib *configurable* (default: Atasan, IT, GA/Aset, Finance, HR; opsi **Klien** untuk *outsourcing*). Default `HARD_BLOCK` tutup exit & *final payroll* + *override* darurat *configurable* (peran khusus + alasan + audit). Bisa dimatikan untuk mode *Payroll Only*. | `business-rules.md` |
| P-12 | Akses `ess` & slip pasca exit | Akses operasional `ess` dicabut saat hari terakhir kerja (atau seketika saat terminasi mendadak) + *instant revocation* Redis. Slip/pajak pasca exit *configurable*: *read-only* **default 90 hari** atau cabut total/email pribadi terverifikasi. | `business-rules.md` |
| P-13 | Cutoff vs tanggal bayar payroll | *Configurable hierarkis* (`tenant` global → override `company`/`pay_group`). Pisah `attendance_cutoff` (default tgl 20) & `pay_date` (default tgl 25); jika libur default dimajukan ke hari kerja sebelumnya. | `business-rules.md` |
| P-14 | Prorata & pembulatan payroll | *Configurable hierarkis*: `WORKING_DAYS`, `CALENDAR_DAYS`, `FIXED_30_DAYS`, `FIXED_DIVISOR` + *split* segmen ubah gaji. `BigDecimal` antara 4–6 desimal (`HALF_UP`); hasil akhir default 0 desimal (`HALF_UP`) + opsi kelipatan. | `business-rules.md` |
| P-15 | Komponen payroll & lembur | Master komponen dinamis + import/rekap untuk *Payroll Only*. Lembur satu pintu `overtime_entry` (`source`: `WORKFLOW` / `UPLOAD` / `MANUAL`), *feature toggle*, mode *hybrid* anti-duplikasi. | `business-rules.md` |
| P-16 | Rilis slip gaji ke `ess` | *Configurable hierarkis*, default **Manual `PUBLISH` setelah `PAID`** (+ jadwal rilis; opsi otomatis). Dilarang tampil saat `DRAFT`/`CALCULATED`/`LOCKED`. Idempotent + audit + export batch PDF privat di RustFS. | `business-rules.md` |
| P-17 | Rapel / koreksi pasca `PAID` | Lewat `payroll_adjustment` (`reference_period`, komponen, alasan wajib, approver *configurable*, audit, baris terpisah di slip). Default periode berikutnya + opsi *off-cycle / supplemental run*. | `business-rules.md` |
| P-19 | Keamanan RustFS & enkripsi PII | Hard floor: backend *streaming proxy* (opsional TTL 60–120 dtk), validasi *magic bytes*, batas 2/5/10 MB, object key UUID, masking, audit. *Configurable runtime*: ClamAV & AES-256-GCM + `key_version` + *blind index* HMAC (`NIK`/`NPWP`/rekening). | `GEMINI.md`, `enkripsi-data.md` |
| P-20 | Default absensi & arah `IN`/`OUT` | *Configurable hierarkis*: IN 60 mnt sebelum, OUT 120 mnt setelah, telat 10 mnt, pulang cepat 0 mnt, koreksi lupa tap 3 hari kerja. `ess`: *smart default* `IN`/`OUT` + ganti arah eksplisit berkonfirmasi (`suggested_direction`, `is_direction_overridden`). | `business-rules.md` |
| P-21 | Prioritas 4 skenario | Fokus UI & QA v1: **1 Perusahaan** (+ uji *Payroll Only*); skema siap *group* (1 atau >1 `employment`) & *outsourcing*. *Billing* outsourcing di luar v1. DB simpan UTC (`TIMESTAMPTZ`) + `timezone` IANA per `company`/lokasi. | `GEMINI.md`, `business-rules.md` |
