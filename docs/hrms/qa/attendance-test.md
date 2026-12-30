# QA Test Scenarios: `hrms/attendance`

- **Modul Acuan**: [`docs/hrms/modules/attendance.md`](../modules/attendance.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ATT-P01** | `BR-ATT-01` | Absensi `IN` & `OUT` shift reguler dan lintas hari | `IN` 21:55 (tgl 10), `OUT` 06:05 (tgl 11) pada shift malam 22:00–06:00. | Keduanya terikat `shift_work_date = tgl 10`; `suggested_direction` saat 06:05 adalah **`OUT`**. |
| **TC-ATT-P02** | `BR-ATT-01` | *Explicit override* arah `IN`/`OUT` | Saat `suggested_direction = OUT`, user pilih ganti ke `IN` + konfirmasi. | Tersimpan dengan `direction = IN`, `suggested_direction = OUT`, **`is_direction_overridden = true`**. |
| **TC-ATT-P03** | `BR-ATT-02` | Geofencing `SINGLE_SITE`, `MULTI_SITE`, & `FREE` | Karyawan absen dalam radius `site` yang di-assign / karyawan remote `FREE`. | Diterima (`201`) lengkap dengan koordinat & `accuracy_m`. |
| **TC-ATT-P04** | `BR-ATT-03` | Scan QR dinamis dari Kiosk toko | Scan QR valid yang sedang tampil di layar `qr_kiosk_device` aktif. | Signature HMAC & slot waktu valid; absensi tersimpan dengan `method = QR`. |
| **TC-ATT-P05** | `BR-ATT-04` | `BREAK_OUT` / `BREAK_IN` mode `DEDUCT_EXCESS` | Jatah istirahat 60 mnt; karyawan istirahat 80 mnt. | `excess_break_minutes = 20` tercatat pada `attendance_summary`. |
| **TC-ATT-P06** | `BR-ATT-05` | Kalkulasi telat `FULL` vs `EXCESS_ONLY` | Toleransi 10 mnt; karyawan datang telat 12 mnt. | Mode `FULL` → `late_minutes = 12`; mode `EXCESS_ONLY` → `late_minutes = 2`. |
| **TC-ATT-P07** | `BR-ATT-07` | Lembur satu pintu `WORKFLOW` & `UPLOAD` | Simpan 1 lembur dari `WORKFLOW` dan 1 dari `UPLOAD` di tanggal berbeda. | Keduanya masuk `overtime_entry` dan terbaca konsisten oleh kalkulasi payroll. |
| **TC-ATT-P08** | `BR-ATT-04`, `BR-ATT-06` | Mode istirahat `LOG_ONLY`/`DEDUCT_ACTUAL` & jalur positif koreksi absensi | Uji `BREAK_OUT`/`BREAK_IN` di kedua mode; ajukan koreksi lupa tap lalu disetujui atasan. | Mode `LOG_ONLY` hanya flag tanpa potong; `DEDUCT_ACTUAL` menghitung jam bersih; koreksi disetujui memperbarui `attendance_summary`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ATT-N01** | `BR-ATT-02` | Absen di luar radius Geofence (`SINGLE_SITE`) | Kirim koordinat 500 m di luar radius 100 m. | Ditolak `400`/`422` dengan pesan di luar area lokasi kerja. |
| **TC-ATT-N02** | `BR-ATT-03` | Scan foto QR lama (lewat WhatsApp) atau `qr_kiosk_device` dicabut | Kirim token QR dari slot waktu 2 menit lalu / perangkat `REVOKED`. | Ditolak `400`/`403`. |
| **TC-ATT-N03** | `BR-ATT-06` | Koreksi absensi di periode `LOCKED` atau lewat batas `BACKDATE` | Submit koreksi pada tanggal periode `LOCKED` atau H-10 (batas 3 hari kerja). | Ditolak `409 Conflict` (`LOCKED`) / `400 Bad Request` (lewat batas *backdate*). |
| **TC-ATT-N04** | `BR-ATT-07` | Konflik lembur `HYBRID` (`WORKFLOW` + `UPLOAD` tanggal sama) | Upload rekap lembur yang bertabrakan dengan lembur `WORKFLOW` di tanggal & karyawan sama. | Tidak menjumlahkan ganda & tidak menimpa diam-diam; ditandai konflik untuk keputusan HR. |
| **TC-ATT-N05** | §4 (Delete) | Coba hapus/ubah `attendance_log` mentah | Request `PUT`/`DELETE` langsung pada `attendance_log`. | Ditolak (`IMMUTABLE`). |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ATT-E01** | `BR-ATT-01`, `H-03` | Lupa `OUT` shift kemarin + *smart default* hari ini | Karyawan tidak tap `OUT` kemarin sampai lewat `shift_end + out_window`. | Sesi kemarin otomatis **`MISSING_OUT`**; hari ini *smart default* kembali **`IN`**. |
| **TC-ATT-E02** | `BR-ATT-04`, `H-03` | Lupa `BREAK_IN` sebelum tap `OUT` | Karyawan tap `BREAK_OUT`, lupa `BREAK_IN`, lalu langsung tap `OUT`. | `OUT` **tetap berhasil**; istirahat ditutup otomatis berstatus **`MISSING_BREAK_IN`** + flag ke HR. |
| **TC-ATT-E03** | `BR-ATT-04` | Istirahat >1× per shift & lintas tengah malam | Shift malam `22:00–06:00`: istirahat `23:45–00:15` & `03:00–03:15`. | Keduanya terikat pada `shift_work_date` yang sama & durasi dijumlah akurat. |
| **TC-ATT-E04** | `BR-ATT-02` | Indikasi Fake GPS (*impossible travel* / `accuracy` buruk) | `IN` di Jakarta 08:00, `OUT` di Surabaya 08:15; atau `accuracy_m = 500`. | Diberi **`risk_flag`** anomali / ditolak sesuai konfigurasi `master-policy`. |
| **TC-ATT-E05** | `BR-ATT-08` | Double-tap lintas perangkat (2 `Idempotency-Key` berbeda) | Tap `IN` bersamaan dari HP & laptop dalam selisih 5 detik. | *Cooldown* & lock per `employment_id` mencegah 2 sesi `IN` terbuka sekaligus. |
| **TC-ATT-E06** | §5, `C-04` | *Race condition* koreksi/approval absensi vs `LOCK` payroll | Jalankan approval koreksi paralel dengan `LOCK` `payroll_period`. | Koordinasi `FOR SHARE` vs `FOR UPDATE` memastikan salah satu menunggu; tidak ada mutasi lolos ke periode terkunci tanpa masuk snapshot. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ATT-R01** | §2, `C-02` | `CLIENT_SUPERVISOR` akses absensi klien lain | Supervisor Klien A request rekap/foto selfie karyawan Klien B. | Ditolak `403 Forbidden`. |
| **TC-ATT-R02** | §2 | `EMPLOYEE` koreksi langsung tanpa workflow | Hit endpoint koreksi admin `HR_ADMIN`. | Ditolak `403 Forbidden`. |
| **TC-ATT-R03** | §2 | Foto selfie absensi diakses user tak berizin | Manipulasi `selfie_doc_id` karyawan lain di URL *streaming proxy*. | Ditolak `403 Forbidden`; akses resmi tercatat di `audit_log`. |
| **TC-ATT-R04** | `H-06`, `BR-MUT-04` | Pindah klien tengah bulan (*outsourcing*) | Karyawan pindah dari Klien A (tgl 1–15) ke Klien B (tgl 16–30). | Export rekap absensi per `work_company_id` membagi tgl 1–15 ke Klien A dan tgl 16–30 ke Klien B. |
