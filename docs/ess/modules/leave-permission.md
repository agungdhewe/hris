# Modul: Pengajuan Cuti & Izin (`ess/leave-permission`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Prioritas 2 — `ess` Mobile-First)
- **Pemilik Bisnis**: HR Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Antarmuka mobile-first bagi karyawan untuk mengajukan **cuti penuh**, **cuti ½ hari (awal/akhir shift)**, **izin telat**, **izin pulang cepat**, **koreksi absensi**, merevisi pengajuan berstatus **`NEED_REVISION`**, serta mengajukan **pembatalan cuti `APPROVED`**.

### In-Scope (v1)
- Daftar pengajuan milik sendiri (*card list* pada layar `< 768px`), filter *collapsible*, & badge status (`DRAFT`, `PENDING`, `NEED_REVISION`, `APPROVED`, `REJECTED`, `CANCELLED`, `EXPIRED`, `BACKDATE`, `ADVANCE_LEAVE`).
- Draft lokal opsional di schema `ess` (`ess_draft_request`, tidak memblokir overlap — `P-03`).
- Submit, revisi (`NEED_REVISION`), tarik/batalkan pengajuan, dan lampiran (maks 5 MB) melalui **API internal `hrms`**.
- Validasi & tampilan pesan jelas untuk overlap, matriks kompatibilitas (`P-04`), saldo kurang, batas `BACKDATE`, dan periode `LOCKED`.
- Tombol **Coba Lagi** aman saat jaringan putus/timeout (`Idempotency-Key`).

### Out-of-Scope (v1)
- Logika kalkulasi saldo, overlap final, & lock period (100% otoritas **`hrms/leave`**).
- Klaim/reimbursement lanjutan (fase berikutnya).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`EMPLOYEE`** | Buat/simpan draft, submit, revisi, dan batalkan pengajuan **miliknya sendiri**; unduh lampiran miliknya sendiri. | `own data` (`employment_id` aktif di *company switcher* — `H-06`). |
| **Alumni / *Read-Only* Pasca Exit** | **Tidak ada akses** pengajuan baru (`P-12`). | — |

---

## 3. Aturan Bisnis & Validasi

- **`BR-ELP-01` — Delegasi Validasi ke `hrms`**: Seluruh submit/revisi/pembatalan dikirim ke API internal `hrms` menggunakan **mTLS / signed internal JWT (30–60 dtk)** + `X-Correlation-Id` (`C-01`). `ess` tidak pernah menulis langsung ke schema `hrms`.
- **`BR-ELP-02` — Draft Lokal vs Overlap (`P-03`)**: `ess_draft_request` dapat disimpan/dibuang bebas tanpa memblokir overlap; saat disubmit menjadi `PENDING`, `hrms` memvalidasi overlap (`PENDING`/`APPROVED`/`NEED_REVISION` memblokir) dan me-*reserve* saldo (`H-02`).
- **`BR-ELP-03` — Cuti ½ Hari, Telat, Pulang Cepat, & *Advance* (`P-04`, `H-02`)**: Form dinamis menampilkan opsi berdasarkan `leave_type` aktif dari `hrms` (opsi paruh awal/akhir shift jika `allow_half_day = true`, badge `ADVANCE_LEAVE` bila saldo akan `< 0`, badge `BACKDATE` bila melewati tanggal hari ini).
- **`BR-ELP-04` — Revisi `NEED_REVISION` (`P-03`, `H-05`)**: Menampilkan catatan alasan atasan & hitung mundur **`revision_due_at`**; setelah diperbaiki dan disubmit ulang, draft lokal dibersihkan dan status kembali `PENDING`.
- **`BR-ELP-05` — UX Mobile-First (`GEMINI.md` 2.2)**: Target sentuh minimal `44×44 px`, *bottom sheet / full-screen dialog* `< 768px`, validasi inline fokus error pertama, konfirmasi custom saat batal/hapus draft, *busy state* (`disable` + `"Mengirim..."` + `cursor: wait`), dan toast `top-center`.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data lokal `ess`**: hanya **`ess_draft_request`** (draft belum disubmit) & **`ess_idempotency_key`** (`docs/ess/database-schema.md`).
- **Dokumen (RustFS via `hrms`)**: lampiran izin/surat dokter (maks 5 MB, *magic bytes*, *streaming proxy*).
- **Kebijakan penghapusan data**: `ess_draft_request` = **`HARD_DELETE`** (saat disubmit/dibuang); pengajuan resmi mengikuti kebijakan `hrms/leave` (`IMMUTABLE` selain `DRAFT`).
- **Audit log**: seluruh aksi resmi tercatat di `audit_log` **`hrms`** (melalui `X-Correlation-Id`).

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada `SUBMIT`, `REVISE`, dan `CANCEL` (aman saat koneksi mobile tidak stabil).
- **Dampak Lock Period**: error `409 Conflict` dari `hrms` ditampilkan ramah tanpa menutup dialog/form agar input user tidak hilang.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: terhubung ke `hrms/leave`, `hrms/attendance` (koreksi), `hrms/master-policy` (`leave_type` & *feature toggle*), serta `hrms/employee` (switcher multi-`employment`).
- **`openapi`**: tidak dipanggil langsung dari `ess`.

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Apakah fitur simpan draft otomatis (*auto-save*) di `ess_draft_request` perlu aktif per ketikan atau cukup tombol *Simpan Draft*.
