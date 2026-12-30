# Modul: Saldo Cuti & Rekap Kehadiran (`ess/leave-balance-summary`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Prioritas 2 — `ess` Mobile-First)
- **Pemilik Bisnis**: HR Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menyediakan tampilan ringkas *read-only* bagi karyawan untuk memantau **saldo cuti per `leave_type`** (`entitled`, `carried_forward`, `used`, **`reserved`**, `available`, dan `expires_at` — `H-02`) serta **rekap kehadiran per periode/bulan** (hadir, telat, pulang cepat, `MISSING_OUT`, izin/cuti, lembur disetujui).

### In-Scope (v1)
- Kartu saldo cuti per jenis (`NUMERIC(5,2)`, badge bila saldo negatif/`ADVANCE_LEAVE`).
- Riwayat mutasi saldo (`leave_balance_ledger`: accrual, reserve, deduct, release, adjustment).
- Rekap kehadiran per `payroll_period` / bulan (diambil langsung dari **`hrms/attendance`**).
- Filter *collapsible* & paginasi mobile ringkas (`< 768px` — `GEMINI.md` 2.2).
- Mengikuti ***company/employment switcher*** bila `person` memiliki >1 `employment` aktif (`H-06`).

### Out-of-Scope (v1)
- Edit saldo atau koreksi rekap langsung (koreksi melalui `ess/leave-permission`).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`EMPLOYEE`** | *Read-only* saldo cuti & rekap kehadiran **miliknya sendiri**. | `own data` (`employment_id` aktif). |
| **Alumni / *Read-Only* Pasca Exit** | Tidak ada akses rekap aktif (`P-12`; hanya `ess/payslip`). | — |

---

## 3. Aturan Bisnis & Validasi

- **`BR-ELB-01` — Single Source of Truth (`P-01`, `H-04`)**: Seluruh angka saldo & rekap dibaca real-time dari API internal `hrms` (dilarang menghitung ulang di JS atau menyalin tabel di schema `ess`).
- **`BR-ELB-02` — Transparansi `reserved` & `ADVANCE_LEAVE`**: Tampilkan jelas perbedaan **`used`** (sudah `APPROVED`) dan **`reserved`** (sedang `PENDING`/`NEED_REVISION`), serta tanda peringatan bila saldo `< 0`.
- **`BR-ELB-03` — Konsistensi Zona Waktu**: Seluruh jam masuk/keluar ditampilkan dalam **`site.timezone`** (IANA) tempat karyawan bertugas (`P-21`, `P-23`).

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data lokal `ess`**: tidak ada tabel lokal khusus (100% *read-through* ke API internal `hrms`).
- **Kebijakan penghapusan data**: *read-only*.
- **Audit log**: tidak wajib per view biasa; akses anomali/unauthorized dicatat di log keamanan `WARN`.

---

## 5. Idempotency, Lock Period & Konkurensi

- Tidak relevan (modul murni baca/`GET`).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: membaca API internal `hrms/leave` & `hrms/attendance` (`C-01`).

---

## 7. Pertanyaan Terbuka

- Tidak ada pertanyaan terbuka tambahan khusus modul ini.
