# Modul: Absensi Mandiri (`ess/attendance`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Prioritas 2 — `ess` Mobile-First)
- **Pemilik Bisnis**: HR Admin / Operasional (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Antarmuka mobile-first bagi karyawan untuk mencatat **`IN` / `OUT`** (dengan ***smart default* + *explicit override*** — `P-20`), **`BREAK_OUT` / `BREAK_IN`** (bila mode istirahat aktif), **Geofencing** (`SINGLE_SITE` / `MULTI_SITE` / `FREE`), **Scan QR dinamis** (untuk SPG/lokasi wajib di tempat), serta melihat riwayat kehadiran harian.

### In-Scope (v1)
- Kartu konteks shift hari ini (nama shift, jam kerja dalam `site.timezone`, flag `CROSS_DAY`/`IRREGULAR`, waktu `IN` terbuka bila ada).
- **Tombol utama `smart default` (`IN` atau `OUT`)** + kontrol sekunder ganti arah eksplisit dengan dialog konfirmasi singkat (`P-20`).
- **Tombol `BREAK_OUT` / `BREAK_IN`** (hanya tampil bila `break_mode != NONE`).
- **Geofencing** (HTML5 Geolocation + pengiriman `accuracy_m`) & **Scan QR** (kamera mobile web).
- Opsi ***live selfie*** (kamera langsung, **bukan pilih galeri**) bila diwajibkan kebijakan `attendance_location_rule`.
- Riwayat log harian & tombol **Coba Lagi** aman (`Idempotency-Key`).

### Out-of-Scope (v1)
- *Offline punch queue* lokal (jika sinyal putus, tampilkan pesan ramah + tombol **Coba Lagi**; `[TBD / PERLU DISKUSI]` PWA offline fase lanjut).
- Deteksi OS-level Fake GPS (dikelola heuristik risiko di **`hrms/attendance`**).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`EMPLOYEE`** | Catat `IN`/`OUT`/`BREAK_OUT`/`BREAK_IN` dan lihat riwayat absensi **miliknya sendiri**. | `own data` (`employment_id` aktif di *company switcher*). |
| **Alumni / *Read-Only* Pasca Exit** | Tidak ada akses absensi (`P-12`). | — |

---

## 3. Aturan Bisnis & Validasi

- **`BR-EAT-01` — Smart Default + Explicit Override (`P-20`, `H-03`)**:
  - `ess` selalu menampilkan `suggested_direction` dari API `hrms` (sudah memperhitungkan ***max open session threshold*** `MISSING_OUT`).
  - Saat user memilih **ganti arah**, wajib tampil **dialog konfirmasi custom** sebelum mengirim `direction` + `suggested_direction` + `is_direction_overridden = true` (+ alasan bila diwajibkan `master-policy`).
- **`BR-EAT-02` — Geofencing & QR (`hrms/attendance`)**:
  - Mode `SINGLE_SITE`/`MULTI_SITE`: meminta izin lokasi browser & mengirim `latitude`, `longitude`, `gps_accuracy_m`. Bila izin GPS ditolak, tampilkan panduan jelas mengaktifkan izin lokasi.
  - Mode `QR`: membuka scanner kamera langsung; mengirim token QR dinamis mentah ke `hrms` untuk validasi HMAC & slot waktu.
- **`BR-EAT-03` — Istirahat (`BREAK_OUT` / `BREAK_IN`)**: Hanya tampil bila `break_mode != NONE`; setelah `IN` tampil tombol sekunder `Mulai Istirahat`, dan saat sedang istirahat tombol utama berubah ke `Selesai Istirahat`. Lupa `BREAK_IN` tidak memblokir tombol `OUT` (`H-03`).
- **`BR-EAT-04` — Busy State & Anti Double-Tap (`GEMINI.md` 2.2)**: Tombol `IN`/`OUT`/`BREAK` wajib di-**disable** (`"Memproses..."`, `aria-busy="true"`, `cursor: wait`) sampai respons diterima, target sentuh minimal `44×44 px`, dan toast `top-center`.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data lokal `ess`**: hanya `ess_idempotency_key` (tidak menduplikasi `attendance_log` — `H-04`).
- **Dokumen (RustFS via `hrms`)**: foto *live selfie* opsional (maks 2 MB, kamera langsung).
- **Kebijakan penghapusan data**: tidak ada aksi hapus di `ess` (`attendance_log` **`IMMUTABLE`** di `hrms`).
- **Audit log**: seluruh log, *override* arah, dan *risk flag* dicatat di **`hrms`**.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada setiap tap `IN`/`OUT`/`BREAK_OUT`/`BREAK_IN` (retry aman).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: terhubung ke `hrms/attendance` & `hrms/shift` melalui API internal (`C-01`).

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Kebutuhan dukungan PWA *offline clock-in queue* untuk area toko/lapangan dengan sinyal buruk pada fase lanjut.
