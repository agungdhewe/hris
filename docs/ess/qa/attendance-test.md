# QA Test Scenarios: `ess/attendance`

- **Modul Acuan**: [`docs/ess/modules/attendance.md`](../modules/attendance.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAT-P01** | `BR-EAT-01` | Tap `IN` & `OUT` mengikuti *smart default* | Buka halaman absensi (belum `IN`) → tap `IN` → buka lagi (sesi terbuka) → tap `OUT`. | Default berubah dari `IN` ke `OUT` dengan konteks shift yang benar; toast `top-center`. |
| **TC-EAT-P02** | `BR-EAT-01` | *Explicit override* arah `IN`/`OUT` | Saat default `OUT`, klik *Ganti ke `IN`* → konfirmasi dialog. | Terkirim dengan `is_direction_overridden = true`; tercatat di `hrms`. |
| **TC-EAT-P03** | `BR-EAT-02` | Absen Geofencing & Scan QR dinamis | Uji absen `SINGLE_SITE` dalam radius dan Scan QR aktif dari Kiosk. | Keduanya sukses (`201`) sesuai validasi `hrms`. |
| **TC-EAT-P04** | `BR-EAT-03` | Flow `BREAK_OUT` → `BREAK_IN` | Saat `break_mode != NONE`, tap *Mulai Istirahat* lalu *Selesai Istirahat*. | Tombol utama berganti sesuai status & durasi tercatat. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAT-N01** | `BR-EAT-02` | Izin GPS ditolak / di luar radius / QR kadaluarsa | Tolak lokasi browser atau scan foto QR lama. | Pesan error jelas ditampilkan di UI; log tidak tersimpan. |
| **TC-EAT-N02** | `BR-EAT-02` | Upload foto galeri saat `require_live_selfie = true` | Coba bypass input file galeri. | UI hanya membuka kamera langsung; server memvalidasi metadata. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAT-E01** | `BR-EAT-04` | Tap ganda saat jaringan lambat | Klik tombol `IN` 2× → koneksi timeout → klik **Coba Lagi**. | Tombol *disabled* (`cursor: wait`); `Idempotency-Key` memastikan hanya 1 log tercipta. |
| **TC-EAT-E02** | `BR-EAT-01` | Shift lintas hari melewati `00:00` | Buka halaman absensi pukul `05:50` pasca `IN` `21:55` kemarin. | Konteks tetap menampilkan shift malam kemarin & default **`OUT`**. |
| **TC-EAT-E03** | `BR-EAT-03`, `H-03` | Lupa `BREAK_IN` lalu tap `OUT` | Sedang status istirahat, langsung klik opsi pulang `OUT`. | `OUT` berhasil; istirahat otomatis `MISSING_BREAK_IN` di `hrms`. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAT-R01** | §2 | Catat absensi atas nama karyawan lain | Manipulasi `employmentId` di payload. | Ditolak `403 Forbidden` oleh API internal `hrms`. |
| **TC-EAT-R02** | §2 | Akun alumni *read-only* pasca exit | Coba tap `IN`/`OUT`. | Ditolak `403 Forbidden`. |
