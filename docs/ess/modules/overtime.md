# Modul: Pengajuan Lembur (`ess/overtime`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Prioritas 2 — `ess` Mobile-First, sesuai `P-15` & `H-04`)
- **Pemilik Bisnis**: HR Admin / Operasional (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menyediakan antarmuka mobile-first bagi karyawan untuk mengajukan lembur (*workflow*), melacak status approval, dan melihat jam lembur yang sudah disetujui — menulis langsung ke kontrak satu pintu **`overtime_entry`** (`source = WORKFLOW`) di **`hrms/attendance`** (`P-15`).

### In-Scope (v1)
- Form pengajuan lembur (`work_date`, jam mulai/selesai, durasi otomatis, alasan/tugas, lampiran opsional).
- Daftar riwayat & status pengajuan lembur milik sendiri (*card list* mobile).
- Revisi (`NEED_REVISION`), pembatalan sebelum `APPROVED`/sebelum `LOCKED`, serta penanda **`BACKDATE`** bila diajukan setelah hari kerja.
- Mengikuti *feature toggle* **`overtime` `WORKFLOW`** (`P-15`); disembunyikan bila perusahaan hanya memakai mode `UPLOAD`.

### Out-of-Scope (v1)
- Kalkulasi rupiah upah lembur (dikerjakan di **`hrms/payroll`**).
- Upload rekap lembur massal (khusus back-office **`hrms/attendance`**).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`EMPLOYEE`** | Ajukan, revisi, batalkan (sebelum final/`LOCKED`), dan lihat riwayat lembur miliknya. | `own data` (`employment_id` aktif). |
| **Alumni / *Read-Only* Pasca Exit** | Tidak ada akses pengajuan baru (`P-12`). | — |

---

## 3. Aturan Bisnis & Validasi

- **`BR-EOT-01` — Satu Pintu `overtime_entry` (`P-15`)**: Saat disetujui penuh, pengajuan menulis ke `overtime_entry` di `hrms` dengan `source = WORKFLOW`.
- **`BR-EOT-02` — Validasi Jam & Shift**: Jam lembur tidak boleh bertabrakan dengan jam kerja reguler shift aktif karyawan pada `shift_work_date` terkait (`hrms` memvalidasi lintas shift malam).
- **`BR-EOT-03` — Lock Period, SLA, & `BACKDATE`**: Mengikuti aturan `P-05`, `P-06`, dan `P-08` (ditolak pada periode `LOCKED`/`CLOSED`, badge `BACKDATE`, & SLA dipotong ke `attendance_cutoff` bila lebih dekat).
- **`BR-EOT-04` — *Feature Toggle***: Bila `company`/`pay_group` menonaktifkan mode `WORKFLOW` (hanya `UPLOAD`/`MANUAL`), menu disembunyikan & endpoint mengembalikan `403`/`404`.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data lokal `ess`**: opsional `ess_draft_request` (`request_type = OVERTIME`) & `ess_idempotency_key`.
- **Dokumen (RustFS via `hrms`)**: lampiran penugasan opsional (maks 5 MB, *magic bytes*).
- **Kebijakan penghapusan data**: draft lokal **`HARD_DELETE`**; pengajuan resmi dikelola `hrms/attendance` (`SOFT_DELETE` hanya `OPEN` belum payroll / `IMMUTABLE` bila `LOCKED`).
- **Audit log**: dicatat di `audit_log` **`hrms`**.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada `SUBMIT`, `REVISE`, dan `CANCEL`.
- **Konkurensi**: ditangani oleh `hrms` (`SELECT ... FOR SHARE` pada `payroll_period` — `C-04`).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: menulis/membaca `hrms/attendance` (`overtime_entry`), `hrms/shift`, dan `hrms/leave` (mesin approval bersama).

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Batas maksimal jam lembur per hari/minggu yang divalidasi di form (selaras regulasi ketenagakerjaan — divalidasi bersama *Senior HR Consultant*).
