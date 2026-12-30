# Modul: Inbox Approval (`ess/approval`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Prioritas 2 — `ess` Mobile-First)
- **Pemilik Bisnis**: HR Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menjadi kotak masuk tunggal bagi **Atasan Langsung**, **Approver Level 1–3**, **Delegasi Aktif**, dan **`CLIENT_SUPERVISOR`** (*outsourcing*) untuk meninjau serta memutus pengajuan cuti/izin, koreksi absensi, dan lembur (`Approve` / **`Minta Revisi` [`REQUEST_REVISION` → `NEED_REVISION`]** / `Reject`), lengkap dengan indikator SLA, `BACKDATE`, `ADVANCE_LEAVE`, dan `OVERDUE`.

### In-Scope (v1)
- Tab *Menunggu Keputusan* & *Riwayat Keputusan*.
- Badge visual jelas: **`BACKDATE`**, **`ADVANCE_LEAVE`**, **`OVERDUE`**, **`DELEGASI`**, dan **`ESKALASI`**.
- Aksi keputusan dengan **custom dialog konfirmasi** (wajib alasan untuk **`Minta Revisi`** & **`Reject`** — `GEMINI.md` 2.2), *busy state* (`cursor: wait`), dan tombol **Coba Lagi** (`Idempotency-Key`).
- Tampilan konteks pendukung (sisa saldo cuti pemohon, jadwal shift hari itu, & lampiran via *streaming proxy*).

### Out-of-Scope (v1)
- *Approval* massal tanpa melihat detail untuk item berisiko tinggi (seperti `BACKDATE` atau `ADVANCE_LEAVE`).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **Atasan Langsung / Approver Level 1–3** | Lihat & putus item yang ditugaskan kepadanya (tidak boleh *self-approval* — `P-07`). | Bawahan langsung / sesuai routing efektif (`P-09`). |
| **Delegasi Aktif** | Memutus item milik pemberi delegasi selama rentang aktif & tipe yang diizinkan (**non-transitif** — `H-05`). | Antrian pemberi delegasi saja. |
| **Penerima Eskalasi `OVERDUE`** | Sesuai mode `master-policy`: `NOTIFY_ONLY` atau default **`ACTIONABLE_APPROVE`** (`H-05`). | Item `OVERDUE` yang dieskalasikan kepadanya. |
| **`CLIENT_SUPERVISOR`** *(Outsourcing)* | Putus pengajuan operasional (cuti/izin/absensi/lembur) karyawan di kliennya; **tanpa** akses gaji/SP/KTP (`C-02`). | `work_company_id` & `site_id` aktif. |

---

## 3. Aturan Bisnis & Validasi

- **`BR-EAP-01` — Keputusan & Alasan Wajib (`P-03`)**:
  - `APPROVE` (hijau/*success*), **`Minta Revisi`** (`REQUEST_REVISION` → `NEED_REVISION`, kuning/*warning*), `REJECT` (merah/*danger*).
  - `REQUEST_REVISION` dan `REJECT` **wajib mengisi alasan** (ditolak `400` bila kosong).
- **`BR-EAP-02` — Jejak Aktor Aktual (`P-07`, `H-05`)**: Semua aksi melalui delegasi atau eskalasi mengirim identitas sesi ke `hrms` sehingga `acted_by`, `delegated_from`, atau `escalated_from` tercatat akurat di `approval_step` & `audit_log`.
- **`BR-EAP-03` — Anti *Race Condition* & *Self-Approval***: Bila item sudah diputus oleh approver lain/delegasi secara bersamaan, `hrms` mengembalikan `409 Conflict` dan `ess` me-refresh daftar otomatis. *Self-approval* selalu diblokir.
- **`BR-EAP-04` — Validasi *Lock Period* (`P-08`)**: Keputusan atas item yang menyentuh periode `LOCKED`/`CLOSED` ditolak `409 Conflict` oleh `hrms`.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data lokal `ess`**: hanya `ess_idempotency_key` (tidak menduplikasi tabel `approval_step` — `H-04`).
- **Dokumen (RustFS via `hrms`)**: preview/download lampiran pengajuan melalui *streaming proxy* terotorisasi (`P-19`, `H-07`).
- **Kebijakan penghapusan data**: tidak ada aksi hapus pada kotak masuk approval (`IMMUTABLE` di `hrms`).
- **Audit log**: seluruh keputusan dicatat di `audit_log` **`hrms`**.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada setiap aksi `APPROVE`/`REQUEST_REVISION`/`REJECT`.
- **Konkurensi**: optimistic/transactional guard di `hrms` mencegah keputusan ganda.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: seluruh baca/tulis melalui API internal `hrms/leave` & `hrms/attendance` (`C-01`).

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Apakah fitur *bulk approve* untuk pengajuan normal (non-`BACKDATE`, non-`ADVANCE_LEAVE`) dibutuhkan pada rilis v1 `ess`.
