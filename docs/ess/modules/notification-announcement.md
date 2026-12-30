# Modul: Notifikasi & Pengumuman (`ess/notification-announcement`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Prioritas 2 — `ess` Mobile-First)
- **Pemilik Bisnis**: HR Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menampilkan **notifikasi transaksi in-app** (status pengajuan, pengingat SLA/`OVERDUE`, delegasi, mutasi, rilis slip gaji `P-16`) dan **pengumuman perusahaan** yang ditargetkan per `company`/`site`/unit, dengan status *read/unread* lintas perangkat yang disimpan di schema `ess` (**`ess_notification_read_state`** — `H-04`).

### In-Scope (v1)
- Kotak masuk notifikasi in-app + badge jumlah *unread* + tandai dibaca (satu / semua).
- *Deep link* langsung ke item terkait (mis. ke detail approval, pengajuan `NEED_REVISION`, atau slip gaji).
- Daftar & detail **pengumuman perusahaan** (sesuai target `company`/`site`/unit).
- Selaras penuh dengan **Kebijakan Notifikasi & Email (`4.6`, `GEMINI.md` 4.5)** — tanpa membocorkan PII/nominal sensitif pada notifikasi umum/email.

### Out-of-Scope (v1)
- *Push notification* native mobile / Web Push PWA (fase berikutnya).
- Chat 2 arah antar karyawan.

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`EMPLOYEE` / Approver / `CLIENT_SUPERVISOR`** | Lihat notifikasi miliknya & pengumuman yang menargetkan `company`/`site`/perannya; tandai *read/unread* miliknya. | `own notifications` & pengumuman sesuai target. |
| **Alumni / *Read-Only* Pasca Exit** | Hanya menerima notifikasi rilis slip gaji / dokumen pajak (tanpa pengumuman internal). | `own data` saja (`P-12`). |

---

## 3. Aturan Bisnis & Validasi

- **`BR-ENA-01` — Status *Read/Unread* Lokal `ess` (`H-04`)**: Status dibaca disimpan di **`ess_notification_read_state`** (`UNIQUE (tenant_id, user_account_id, notification_ref_id)`), sehingga sinkron di semua perangkat yang digunakan user tersebut.
- **`BR-ENA-02` — Privasi Notifikasi & *Deep Link* (`4.6`)**: Notifikasi umum dan email tidak boleh memuat nominal gaji, NIK, NPWP, rekening, isi SP, atau detail medis — gunakan pesan netral + *deep link* terautentikasi.
- **`BR-ENA-03` — Anti Duplikat & Target Scoping**: Retry worker `notification_outbox` di `hrms` tidak boleh menampilkan notifikasi duplikat. Pengumuman hanya tampil bagi penerima dalam `tenant_id`, `company_id`, dan `site_id`/unit yang ditargetkan.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data lokal `ess`**: **`ess_notification_read_state`** (`docs/ess/database-schema.md`).
- **Kebijakan penghapusan data**: notifikasi tidak dihapus permanen oleh user (arsip otomatis sesuai retensi `[TBD / PERLU DISKUSI]`).
- **Audit log**: pembuatan pengumuman & broadcast email dicatat di `audit_log` **`hrms`**.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: aksi *mark-as-read* bersifat idempotent alami (`INSERT ... ON CONFLICT DO NOTHING` pada `ess_notification_read_state`).

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: membaca daftar notifikasi & pengumuman dari API internal `hrms` (`notification_outbox` — `C-01`).

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Masa retensi notifikasi in-app sebelum diarsipkan (mis. 6–12 bulan).
