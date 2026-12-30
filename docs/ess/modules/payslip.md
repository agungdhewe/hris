# Modul: Slip Gaji (`ess/payslip`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Prioritas 2 — `ess` Mobile-First)
- **Pemilik Bisnis**: Payroll Officer (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Memungkinkan karyawan aktif (dan **eks-karyawan** selama masa *read-only* **default 90 hari** bila mode tersebut diaktifkan — `P-12`) melihat ringkasan serta mengunduh PDF **slip gaji** yang sudah resmi di-**`PUBLISH`** oleh Payroll (`P-16`), termasuk baris terpisah untuk rapel/`payroll_adjustment` (`P-17`) dan slip `OFF_CYCLE`.

### In-Scope (v1)
- Daftar periode slip gaji yang **`is_published = true`** (memisahkan `REGULAR` vs `OFF_CYCLE`).
- Detail komponen pendapatan, potongan, PPh 21, BPJS, *take-home pay*, dan baris terpisah rapel (`reference_period`).
- Unduh PDF slip gaji melalui **backend *streaming proxy* terotorisasi** (`P-19`, `H-07` — tidak pernah URL RustFS publik).
- Mode *read-only* pasca exit (**default 90 hari** *configurable* — `P-12`).
- Isolasi riwayat slip per `employment_id` (*group* multi-employment & *rehire* — `H-06`).

### Out-of-Scope (v1)
- Menampilkan slip berstatus `DRAFT` / `CALCULATED` / `LOCKED` (dilarang keras — `P-16`).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`EMPLOYEE` (Aktif)** | Lihat & unduh slip gaji **`is_published = true` miliknya sendiri**. | `own data` (`employment_id` yang dipilih di switcher). |
| **Alumni / Eks-Karyawan** *(bila mode *read-only* aktif)* | Hanya lihat & unduh slip gaji / dokumen pajak historis `employment` yang berakhir hingga batas hari konfigurasi (**default 90 hari** — `P-12`). | `own data` (`employment_id` lama saja). |
| **`CLIENT_SUPERVISOR` / Karyawan Lain** | **Dilarang keras** mengakses slip gaji karyawan lain (`C-02`). | — |

---

## 3. Aturan Bisnis & Validasi

- **`BR-EPS-01` — Hanya Slip `PUBLISHED` (`P-16`)**: Slip dari run `DRAFT`/`CALCULATED`/`LOCKED` (atau `PAID` bila mode manual `PUBLISH` belum dieksekusi) **tidak boleh muncul** dan akses langsung ke endpoint-nya wajib ditolak `403`/`404`.
- **`BR-EPS-02` — Unduh Aman & Audit (`P-19`, `H-07`)**: Download PDF melalui *streaming proxy* `hrms` dengan header `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`, dan `Content-Disposition: attachment`. Setiap unduhan tercatat di `audit_log` **`hrms`**.
- **`BR-EPS-03` — Akses Pasca Exit & *Rehire* (`P-12`, `H-06`)**: Setelah masa *read-only* berakhir (default 90 hari), akses otomatis ditolak. Pada kasus *rehire*, slip `employment` lama dan `employment` baru tetap terisolasi per `employment_id`.
- **`BR-EPS-04` — Transparansi Rapel & `OFF_CYCLE` (`P-17`)**: Baris `payroll_adjustment` ditampilkan jelas terpisah beserta label periode asal; slip `OFF_CYCLE` diberi label **`OFF-CYCLE / KOREKSI`**.
- **`BR-EPS-05` — Privasi Layar**: Nominal pada daftar ringkas dapat diberi *toggle* tampil/sembunyi (ikon mata) di layar mobile agar tidak mudah terlihat orang di sekitar (*shoulder-surfing protection* ringan).

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data lokal `ess`**: tidak ada tabel slip lokal (`H-04`).
- **Dokumen (RustFS via `hrms`)**: PDF slip gaji (`payslip_document`).
- **Kebijakan penghapusan data**: *read-only* (`IMMUTABLE` di `hrms`).
- **Audit log**: setiap unduhan/view detail slip gaji tercatat di `audit_log` **`hrms`**.

---

## 5. Idempotency, Lock Period & Konkurensi

- Tidak relevan (murni baca/unduh).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: membaca API internal `hrms/payroll` (`C-01`).

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Apakah perlu *re-authentication* / konfirmasi password tambahan sebelum membuka/mengunduh PDF slip gaji di `ess` (opsional *configurable* per `company`).
