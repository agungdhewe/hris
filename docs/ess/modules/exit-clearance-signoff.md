# Modul: Sign-Off Exit Clearance (`ess/exit-clearance-signoff`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Prioritas 2 — `ess` Mobile-First, sesuai `P-11` & `H-04`)
- **Pemilik Bisnis**: HR Admin (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menyediakan antarmuka ringan di `ess` agar **Atasan Langsung** dan **`CLIENT_SUPERVISOR`** (*outsourcing*) dapat memverifikasi dan melakukan *sign-off* item *checklist* `exit-clearance` (mis. serah terima pekerjaan / pengembalian aset lokasi klien) **tanpa perlu diberi akses ke back-office `hrms`** (`P-11`, `H-04`).

### In-Scope (v1)
- Daftar item `exit-clearance` yang ditugaskan ke atasan / `CLIENT_SUPERVISOR` yang login.
- Aksi **`CLEARED`** atau **`REJECTED`** (+ catatan wajib bila `REJECTED` atau ada kewajiban aset/serah terima).
- Mengikuti *feature toggle* modul `exit-clearance` (tersembunyi pada mode ***Payroll Only***).

### Out-of-Scope (v1)
- Penutupan final `exit_case`, *override* `HARD_BLOCK`, `WAIVED`, atau akses ke nominal *final payroll* (khusus back-office **`hrms/exit-clearance`**).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **Atasan Langsung** | Lihat & putus (`CLEARED`/`REJECTED`) item miliknya. | Bawahan yang sedang `exit_case` aktif. |
| **`CLIENT_SUPERVISOR`** *(Outsourcing)* | Lihat & putus item **`Perusahaan Klien`** untuk karyawan penempatan kliennya; **dilarang** melihat nominal gaji/SP/KTP (`C-02`). | `work_company_id` & `site_id` aktif. |
| **`EMPLOYEE` (non-atasan)** | Tidak memiliki akses. | — |

---

## 3. Aturan Bisnis & Validasi

- **`BR-ECS-01` — Hanya Item Miliknya**: User hanya dapat memperbarui item `exit_clearance_item` yang memang ditugaskan kepadanya (`owner_role` / `work_company_id` cocok).
- **`BR-ECS-02` — Alasan Wajib Saat `REJECTED`**: Menandai item **`REJECTED`** wajib mengisi catatan alasan (agar HR & karyawan mengetahui tindak lanjut yang kurang).
- **`BR-ECS-03` — Dampak ke `HARD_BLOCK` (`P-11`)**: Setiap update langsung tercermin pada status `exit_case` di `hrms` (memperbarui penghalang *final payroll*).

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data lokal `ess`**: hanya `ess_idempotency_key` (tidak menduplikasi tabel `exit_clearance_*` — `H-04`).
- **Kebijakan penghapusan data**: tidak ada aksi hapus (`IMMUTABLE` di `hrms`).
- **Audit log**: seluruh `CLEARED`/`REJECTED` tercatat di `audit_log` **`hrms`**.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada aksi sign-off.
- **Konkurensi**: optimistic locking (`@Version`) ditangani oleh `hrms`.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: terhubung langsung ke API internal `hrms/exit-clearance` (`C-01`).

---

## 7. Pertanyaan Terbuka

- Tidak ada pertanyaan terbuka tambahan khusus modul ini.
