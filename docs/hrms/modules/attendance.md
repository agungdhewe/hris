# Modul: Absensi, Rekonsiliasi & Lembur (`hrms/attendance`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Gelombang 2 — Operasional Harian)
- **Pemilik Bisnis**: HR Admin / Operasional (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-31

---

## 1. Tujuan & Ruang Lingkup

Mengelola pencatatan absensi mentah (`IN`, `OUT`, `BREAK_OUT`, `BREAK_IN`), validasi lokasi (**Geofencing** & **Scan QR dinamis / Kiosk Display**), rekonsiliasi harian terhadap jadwal shift (termasuk shift lintas hari & *irregular*), koreksi absensi, serta kontrak satu pintu data lembur (**`overtime_entry`**: `WORKFLOW` / `UPLOAD` / `MANUAL` — `P-15`).

### In-Scope (v1)
- Pencatatan log absensi (`IN`/`OUT`) dengan **smart default + explicit override** (`P-20`), idempotency, dan penyimpanan UTC (`TIMESTAMPTZ`).
- **Metode validasi absensi `ess`**:
  - **Geofencing**: mode per `assignment`/`employment`: **`SINGLE_SITE`**, **`MULTI_SITE`**, atau **`FREE` (remote/lapangan)**, dilengkapi mitigasi heuristik anti-Fake GPS.
  - **Scan QR (Kiosk Display)**: mode **layar QR dinamis** (halaman khusus *kiosk* toko/lokasi yang di-serve `hrms` dengan token berputar tiap 10–30 detik) untuk karyawan wajib di tempat (mis. SPG toko).
- **Clock-IN/OUT istirahat (`BREAK_OUT`/`BREAK_IN`)**: mode `NONE` (default) / `LOG_ONLY` / `DEDUCT_EXCESS` / `DEDUCT_ACTUAL`.
- **Rekonsiliasi harian (`attendance_summary`)**: hitung menit telat (`FULL`/`EXCESS_ONLY` — `H-03`), pulang cepat, `MISSING_OUT`/`MISSING_BREAK_IN`, *excess break*, dan integrasi izin telat/pulang cepat/cuti.
- **Koreksi absensi** (alur pengajuan ber-`BACKDATE` & SLA `P-05`/`P-06`, atau koreksi langsung HR Admin dengan alasan wajib + audit).
- **Data lembur satu pintu (`overtime_entry`)** (`P-15`): `WORKFLOW` / `UPLOAD` / `MANUAL` + proteksi anti-duplikasi mode *hybrid*.
- **Import rekap absensi / lembur** (CSV/XLSX) untuk mode ***Payroll Only***.

### Out-of-Scope (v1)
- Deteksi OS-level *mock location* / Fake GPS (keterbatasan teknis browser mobile web; diatasi dengan mitigasi berlapis + opsi selfie/QR).
- Integrasi mesin absensi fingerprint/face eksternal real-time (`openapi` fase 3 — `P-18`).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`HR_ADMIN`** | Baca semua log/rekap, koreksi absensi (alasan wajib + audit), kelola lokasi Geofence & perangkat **`qr_kiosk_device`**, import rekap absensi/lembur. | `employer_company_id` yang ditugaskan (RLS `tenant_id`). |
| **`CLIENT_SUPERVISOR`** *(Outsourcing)* | Baca rekap kehadiran & kelola/setujui lembur/koreksi operasional karyawan di lokasi kliennya; lihat flag risiko Fake GPS. | `work_company_id` & `site_id` aktif miliknya (`C-02`). |
| **`PAYROLL_OFFICER`** | Baca `attendance_summary` & `overtime_entry`; pada mode ***Payroll Only*** dapat mengunggah rekap absensi/lembur. | `employer_company_id` yang ditugaskan. |
| **`AUDITOR`** | *Read-only* log absensi, flag anomali, & `audit_log`. | Sesuai `tenant_id` / `company_id`. |
| **`EMPLOYEE`** | Catat `IN`/`OUT`/`BREAK_OUT`/`BREAK_IN`, lihat rekap & ajukan koreksi/lembur miliknya sendiri lewat API `ess`. | `own data` saja. |

---

## 3. Aturan Bisnis & Validasi

- **`BR-ATT-01` — Smart Default `IN`/`OUT` + Explicit Override (`P-20`, `H-03`)**:
  - Backend menghitung `suggested_direction` berdasarkan sesi `IN` terbuka & jadwal shift aktif.
  - Bila melewati ***max open session threshold*** (`shift_end + out_window`), sesi lama otomatis berstatus **`MISSING_OUT`** sehingga `suggested_direction` shift berikutnya kembali **`IN`**.
  - User dapat mengganti arah secara eksplisit (dengan dialog konfirmasi di `ess`); backend menyimpan `direction`, `suggested_direction`, dan `is_direction_overridden` (+ alasan opsional/wajib sesuai `master-policy`).
- **`BR-ATT-02` — Geofencing & Mitigasi Fake GPS**:
  - Mode per `assignment`/`employment`: **`SINGLE_SITE`** (wajib dalam radius `site.geofence_radius_m` site utama `assignment.site_id`), **`MULTI_SITE`** (site utama **atau** salah satu **`employment_allowed_site`** aktif dalam rentang `valid_from..valid_to`), **`FREE`** (tanpa blokir radius, koordinat tetap dicatat bila tersedia).
  - **Mitigasi berlapis di mobile web**: simpan `latitude`, `longitude`, `gps_accuracy_m`, `ip_address`, `user_agent`, `server_received_at` (UTC); tolak akurasi di luar batas *configurable* (mis. `> 100–200 m`); beri **`risk_flag`** bila terdeteksi *impossible travel* antar log `IN`/`OUT` atau *timestamp drift* ekstrem.
  - Opsi *toggle* **`require_live_selfie`** (kamera langsung, simpan privat di RustFS) per `company`/`site`/`assignment`.
- **`BR-ATT-03` — Scan QR Dinamis (Kiosk Display)**:
  - Setiap lokasi QR mendaftarkan perangkat **`qr_kiosk_device`** (token/secret perangkat di-hash, dapat dicabut instan oleh HR Admin).
  - Layar Kiosk menampilkan **QR dinamis yang berputar tiap 10–30 detik** (*configurable*, token HMAC bertanda tangan: `site_id` + `device_id` + `time_slot` + signature).
  - Backend memvalidasi signature & jendela waktu toleransi (maks ±1 slot) — **QR statis / foto lama via WhatsApp otomatis ditolak (`400`/`409`)**.
  - Opsional kombinasi dengan cek Geofence ringan atau IP Wi-Fi toko.
- **`BR-ATT-04` — Clock-IN/OUT Istirahat (`BREAK_OUT` / `BREAK_IN`)**:
  - Mengikuti `break_mode` (`NONE` / `LOG_ONLY` / `DEDUCT_EXCESS` / `DEDUCT_ACTUAL`) dari `shift`/`company`/`tenant`.
  - Mendukung **>1× istirahat** dalam 1 shift dan istirahat melintasi pukul `00:00` (tetap terikat ke `shift_work_date` yang sama).
  - Bila lupa `BREAK_IN` saat tap `OUT`, tap `OUT` **tetap diizinkan** dan sesi istirahat ditutup otomatis sebagai **`MISSING_BREAK_IN`** + flag ke HR (`H-03`).
- **`BR-ATT-05` — Kalkulasi Telat & Pulang Cepat**:
  - Mengacu pada `shift_work_date` (UTC dikonversi ke `site.timezone`), izin telat/pulang cepat/cuti ½ hari `APPROVED`, serta `grace_mode`: **`FULL`** *(default: lewat grace dihitung penuh sejak jadwal mulai)* atau **`EXCESS_ONLY`** *(hanya selisih setelah grace — `H-03`)*.
  - Status kerja/libur untuk shift lintas hari mengikuti **`BY_SHIFT_WORK_DATE`**.
- **`BR-ATT-06` — Koreksi Absensi & *Backdate* (`P-05`, `P-20`)**:
  - Batas pengajuan koreksi lupa tap default **3 hari kerja** (*configurable*). Start SLA dari `submitted_at`, diberi badge `BACKDATE`.
  - Koreksi wajib menyertakan alasan; koreksi pada periode `LOCKED`/`CLOSED` **ditolak (`409 Conflict`)**.
- **`BR-ATT-07` — Lembur Satu Pintu (`overtime_entry`, `P-15`)**:
  - Semua sumber lembur (`WORKFLOW`, `UPLOAD`, `MANUAL`) menulis ke **`overtime_entry`** yang sama.
  - Pada mode **`HYBRID`**, sistem wajib menolak/menandai konflik bila tanggal & `employment_id` sama sudah memiliki record `WORKFLOW` saat `UPLOAD` masuk (dilarang menjumlahkan ganda atau menimpa diam-diam).
- **`BR-ATT-08` — Double-Tap Lintas Perangkat**: Selain `Idempotency-Key`, backend menerapkan *cooldown* bisnis singkat (mis. tolak `IN`/`OUT` duplikat berjarak `< 1–2 menit` dengan arah sama pada `employment_id` yang sama) untuk mencegah klik paralel dari 2 tab/perangkat berbeda (`review-business-rules.md` 3.3 #3).

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Entitas bisnis utama** *(PK: `BIGINT GENERATED BY DEFAULT AS IDENTITY`, RLS `tenant_id`)*:
  - `attendance_location_rule` (`assignment_id` / `employment_id`, mode `SINGLE_SITE`/`MULTI_SITE`/`FREE`, `require_qr`, `require_live_selfie`)
  - `site_geofence` (`site_id`, `latitude`, `longitude`, `radius_m`)
  - `qr_kiosk_device` (`site_id`, `device_code`, `secret_hash`, `rotation_seconds`, `status`: `ACTIVE`/`REVOKED`)
  - `attendance_log` (`employment_id`, `site_id`, `shift_assignment_id`, `shift_work_date`, `direction`: `IN`/`OUT`, `suggested_direction`, `is_direction_overridden`, `method`: `GEOFENCE`/`QR`/`IMPORT`/`MANUAL`, `punched_at` UTC, `lat`/`lng`/`accuracy_m`, `risk_flag`, `selfie_doc_id`, `idempotency_key`)
  - `break_log` (`attendance_log_in_id`, `shift_work_date`, `break_out_at`, `break_in_at`, `status`: `CLOSED`/`MISSING_BREAK_IN`)
  - `attendance_summary` (hasil rekonsiliasi per `(employment_id, shift_work_date)`: status hadir, `late_minutes`, `early_leave_minutes`, `excess_break_minutes`, `net_work_minutes`, `is_missing_out`)
  - `attendance_correction_request` (workflow koreksi + `is_backdate`, alasan, lampiran)
  - `overtime_entry` (`employment_id`, `work_date`, `minutes`, `source`: `WORKFLOW`/`UPLOAD`/`MANUAL`, `status`, `payroll_period_id`)
- **Dokumen terkait (RustFS)**: foto selfie absensi opsional (`jpg/jpeg/png/webp`, maks 2 MB) & lampiran koreksi absensi (maks 5 MB) — lewat *streaming proxy* terotorisasi (`P-19`, `H-07`).
- **Kebijakan penghapusan data**:
  - `attendance_log` & `break_log`: **`IMMUTABLE`** — tidak pernah dihapus/diubah langsung; koreksi dilakukan via record koreksi resmi (`attendance_correction_request` / `MANUAL` entry) agar jejak mentah selalu utuh.
  - `attendance_summary`: di-recompute otomatis selama periode `OPEN`; **`IMMUTABLE`** pada periode `LOCKED`/`CLOSED`.
  - `overtime_entry`: **`SOFT_DELETE`** hanya pada periode `OPEN` (bila belum diproses payroll); **`IMMUTABLE`** pada periode `LOCKED`/`CLOSED`.
  - `qr_kiosk_device`: **`NON_AKTIF` / `REVOKED`**.
- **Audit log**: setiap koreksi absensi, `override` arah `IN`/`OUT` (bila dikonfigurasi), aktivasi/pencabutan `qr_kiosk_device`, import massal, penyelesaian konflik lembur *hybrid*, serta akses foto selfie wajib tercatat di `audit_log`.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada `IN`/`OUT`, `BREAK_OUT`/`BREAK_IN`, koreksi, dan import; plus *cooldown* bisnis lintas perangkat (`BR-ATT-08`).
- **Konkurensi**:
  - Gunakan `SELECT ... FOR SHARE` terhadap `payroll_period` terkait saat menyimpan mutasi/approval absensi & lembur (`C-04`) agar tidak terjadi *race condition* TOCTOU dengan proses `LOCK` payroll.
  - Gunakan lock per `employment_id` saat `IN`/`OUT` untuk mencegah dua sesi `IN` terbuka secara paralel.
- **Dampak Lock Period**: seluruh koreksi, approval absensi, dan mutasi `overtime_entry` pada tanggal `LOCKED`/`CLOSED` ditolak (`409 Conflict`).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **Modul lain di `hrms`**: membaca `shift` & `master-policy`; menyediakan `attendance_summary` dan `overtime_entry` ke `payroll` (termasuk *split* rekap per `work_company_id` bila karyawan *outsourcing* pindah klien tengah bulan — `H-06`).
- **`ess`**: menyediakan UI absensi mobile-first (`smart default IN/OUT + explicit override`, `BREAK_OUT`/`BREAK_IN`, kamera *live selfie* / scanner QR), pengajuan koreksi (`BACKDATE`), dan `overtime` (`WORKFLOW`).
- **`openapi` (fase berikutnya)**: menerima log mesin absensi eksternal (UTC + `device_id` + `Idempotency-Key`) yang menulis ke pipeline rekonsiliasi yang sama.

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Batas default radius Geofence (mis. 50–100 m) & batas `gps_accuracy_m` maksimal (mis. 100 m).
- `[TBD / PERLU DISKUSI]` Fallback operasional saat tablet/layar QR Kiosk toko offline (mis. izin manual supervisor / foto + geofence sementara).
- `[TBD / PERLU DISKUSI]` Formula pengali lembur resmi (PP 35/2021: `1/173`, `1,5×`/`2×` hari kerja, `2×`/`3×`/`4×` hari libur) — divalidasi bersama *Senior HR Consultant* saat desain modul `payroll`.
