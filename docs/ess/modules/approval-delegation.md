# Modul: Delegasi Approval (`ess/approval-delegation`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Prioritas 2 — `ess` Mobile-First)
- **Pemilik Bisnis**: HR Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Memungkinkan pemegang wewenang approval mengatur **delegasi sementara** (mis. saat cuti atau dinas luar) dengan memilih penerima delegasi, rentang tanggal aktif, dan tipe pengajuan yang didelegasikan, serta mencabutnya lebih awal kapan saja (`P-07`, `H-05`).

### In-Scope (v1)
- Buat, lihat daftar aktif/riwayat, dan **cabut lebih awal (`REVOKED`)** delegasi approval.
- Pemilihan penerima delegasi menggunakan ***searchable combobox*** (`GEMINI.md` 2.2).
- Validasi penuh dari `hrms` (durasi maks default 30 hari, cakupan `tenant`/unit/`company`, anti *self-delegation*, anti *circular*, non-transitif, dan larangan delegasi ke karyawan non-aktif/exit).

### Out-of-Scope (v1)
- Delegasi permanen tanpa batas tanggal (harus lewat mutasi/RBAC resmi).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **Pemegang Wewenang Approval** *(Atasan / Approver)* | Buat & cabut delegasi **miliknya sendiri**. | `own delegation` dalam 1 `tenant` & cakupan akses (`P-07`). |
| **`HR_ADMIN`** | Dapat melihat/mencabut delegasi atas nama atasan (mis. atasan sakit mendadak) lewat `hrms`. | `employer_company_id`. |
| **`EMPLOYEE` (non-approver)** | Menu tidak tampil / ditolak `403`. | — |

---

## 3. Aturan Bisnis & Validasi

- **`BR-EAD-01` — Batas Durasi & Cakupan (`P-07`)**: Mengikuti konfigurasi `master-policy` (default maks **30 hari kalender**, aturan lintas level/unit/company). **Hard limit**: tidak boleh lintas `tenant`.
- **`BR-EAD-02` — Hard Rules Pengaman (`P-07`, `H-05`)**: Tolak *self-delegation*, *circular delegation* (`A → B → A`), *chain/transitive delegation* (`C` tidak mewarisi antrian `A`), serta delegasi ke karyawan **non-aktif / sedang proses exit**.
- **`BR-EAD-03` — Berakhir / Dicabut Lebih Awal**: Saat `end_date` lewat atau dicabut (`REVOKED`), item `PENDING` **otomatis kembali ke approver asli**. Keputusan yang *sudah* diambil tetap mencatat `acted_by` + `delegated_from`.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data lokal `ess`**: hanya `ess_idempotency_key` (tidak menduplikasi `approval_delegation` — `H-04`).
- **Kebijakan penghapusan data**: tidak ada `HARD_DELETE` (pencabutan memakai status **`REVOKED`** di `hrms`).
- **Audit log**: pembuatan dan pencabutan wajib tercatat di `audit_log` **`hrms`**.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada `POST` buat & `POST` cabut delegasi.
- **Konkurensi**: validasi anti-*circular* dilakukan secara transaksional di `hrms`.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: memanggil API internal `hrms/leave` (`approval_delegation`) & `notification_outbox` (notifikasi ke penerima delegasi).

---

## 7. Pertanyaan Terbuka

- Tidak ada pertanyaan terbuka tambahan khusus modul ini.
