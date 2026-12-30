# Modul: Exit Clearance & Offboarding (`hrms/exit-clearance`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Gelombang 3 — Siklus Hidup Karyawan)
- **Pemilik Bisnis**: HR Admin / Finance (`[TBD / PERLU DISKUSI]` penamaan jabatan resmi)
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Mengelola proses pengunduran diri (`RESIGNATION`), berakhir kontrak, maupun terminasi (`TERMINATION`), *checklist* verifikasi lintas departemen (termasuk **Perusahaan Klien** pada *outsourcing*), **blokir penutupan exit & *final payroll* (`P-11`)**, serta pencabutan akses operasional `ess` + mode akses slip/pajak pasca exit (`P-12`).

### In-Scope (v1)
- Pembuatan **`exit_case`** (tanggal resign/last working day, jenis exit, alasan, opsi batal resign sebelum tuntas).
- Pembuatan *checklist* otomatis dari **`exit_clearance_template`** (`master-policy` `P-11`, termasuk checklist `Atasan Langsung`, `IT`, `GA/Aset`, `Finance`, `HR`, dan opsional `Perusahaan Klien`).
- Status item: `OPEN` / `CLEARED` / `REJECTED` / **`WAIVED`** (kasus PHK/mangkir dengan alasan wajib + audit — `M-02`).
- **Default `HARD_BLOCK`** terhadap penutupan exit & finalisasi *final payroll* selama masih ada item wajib belum `CLEARED`/`WAIVED` + **opsi *override* darurat *configurable*** (`P-11`).
- Peringatan sisa **saldo cuti negatif (*advance leave* — `H-02`)** untuk *final payroll*.
- Pencabutan akses operasional `ess` pada hari terakhir kerja (atau seketika untuk terminasi mendadak) + mode akses slip gaji pasca exit (**default *read-only* 90 hari** — `P-12`).
- Nonaktif pada mode ***Payroll Only*** (`module_toggle`).

### Out-of-Scope (v1)
- Kalkulasi detail pesangon/UPMK/UPH otomatis berdasarkan seluruh pasal PP 35/2021 (akan dirinci bersama *Senior HR Consultant* di modul `payroll`).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran | Hak Akses | Cakupan Data |
| :--- | :--- | :--- |
| **`HR_ADMIN`** | Buat `exit_case`, pantau seluruh checklist, tutup exit, verifikasi email pribadi eks-karyawan (`M-04`), cabut akses seketika (*instant revocation*), dan proses batal resign. | `employer_company_id` yang ditugaskan (RLS `tenant_id`). |
| **Unit PIC (IT / GA / Finance)** | Hanya update item clearance milik unitnya (`CLEARED`/`REJECTED` + catatan/nominal kewajiban). | Item unitnya saja (`tenant_id` & `company_id`). |
| **Atasan Langsung / `CLIENT_SUPERVISOR`** | Sign-off item serah terima / aset klien melalui **`ess` (`exit-clearance-signoff`, `H-04`)** tanpa akses back-office `hrms`. | Bawahan / `work_company_id` & `site_id` aktif. |
| **HR Head / Direktur Finance** *(peran khusus)* | Eksekusi **`override` darurat `HARD_BLOCK`** (bila fitur *override* aktif di `master-policy` — `P-11`). | Sesuai `employer_company_id`. |
| **`PAYROLL_OFFICER`** | Baca status clearance & nominal catatan Finance/cuti negatif sebagai syarat finalisasi *final payroll*. | `employer_company_id`. |
| **`AUDITOR`** | *Read-only* seluruh `exit_case`, *override*, `WAIVED`, & `audit_log`. | Sesuai `tenant_id` / `company_id`. |

---

## 3. Aturan Bisnis & Validasi

- **`BR-EX-01` — Template *Snapshot* (`P-11`)**: Saat `exit_case` dibuat, item *checklist* di-*snapshot* dari `exit_clearance_template` (perubahan template berikutnya tidak mengubah *case* yang sedang berjalan). Pada *outsourcing*, item `Perusahaan Klien` otomatis ditambahkan bila dikonfigurasi.
- **`BR-EX-02` — Blokir `HARD_BLOCK` & *Override* Darurat (`P-11`)**:
  - Selama masih ada item wajib berstatus `OPEN` atau `REJECTED`, sistem **memblokir (`409 Conflict`)** penutupan `exit_case` maupun finalisasi **`final payroll`**.
  - Bila kebijakan `exit_override_enabled = true`, peran khusus dapat mengeksekusi *override* dengan **alasan wajib + `audit_log` permanen**.
  - Untuk item spesifik yang tidak mungkin diselesaikan (mis. karyawan mangkir/meninggal), item dapat ditandai **`WAIVED`** oleh peran berwenang + alasan wajib + audit (`M-02`).
- **`BR-EX-03` — Batal Resign (*Withdraw*, `M-02`)**: Sebelum `exit_case` berstatus `COMPLETED`, HR Admin dapat membatalkan proses resign (`CANCELLED` + alasan wajib). Jika akses operasional sempat dicabut lebih awal, HR Admin melakukan pemulihan akses secara eksplisit (tercatat di `audit_log`).
- **`BR-EX-04` — Pencabutan Akses `ess` & Mode Pasca Exit (`P-12`, `C-01`)**:
  - Pada akhir `last_working_day` (via job terjadwal ber-ShedLock), atau **seketika** saat HR Admin menekan *Revoke Akses*, seluruh session aktif di Redis (`user_sessions:{tenantId}:{userId}`) langsung dihapus.
  - Akses slip gaji & dokumen pajak pasca exit mengikuti konfigurasi `company`: **mode *read-only* (default 90 hari)** atau cabut total/kirim email pribadi berpassword (`P-12`, `4.6`).
  - Pada skenario *group/outsourcing*: bila `person` masih memiliki `employment`/`assignment` aktif lain dalam `tenant` yang sama, yang dicabut **hanya akses `company`/klien yang berakhir**.
- **`BR-EX-05` — Pengalihan Antrian Approval & Delegasi**: Saat karyawan masuk status keluar / selesai `last_working_day`, seluruh antrian approval `PENDING` miliknya dialihkan (`P-09`) dan seluruh delegasi aktif yang melibatkan dirinya otomatis diakhiri/dilarang (`P-07`).
- **`BR-EX-06` — Verifikasi Email Pribadi & Saldo Cuti Negatif**: Checklist HR wajib mencakup verifikasi email pribadi (untuk pengiriman dokumen pasca exit bila dipakai — `M-04`). Bila karyawan memiliki saldo cuti *advance* (`< 0`, `H-02`), tampilkan peringatan otomatis ke Finance/Payroll.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Entitas bisnis utama** *(PK: `BIGINT GENERATED BY DEFAULT AS IDENTITY`, RLS `tenant_id`)*:
  - `exit_case` (`employment_id`, `exit_type`: `RESIGNATION`/`PKWT_END`/`TERMINATION`/`RETIREMENT`/`DECEASED`, `notice_date`, `last_working_day`, `status`: `IN_PROGRESS`/`COMPLETED`/`CANCELLED`, `override_by`, `override_reason`, `completed_at`, `version`)
  - `exit_clearance_item` (`exit_case_id`, `unit_code`, `item_name`, `owner_role`, `is_mandatory`, `status`: `OPEN`/`CLEARED`/`REJECTED`/`WAIVED`, `amount_deduction` NUMERIC(18,2) NULL, `notes`/`reason`, `updated_by`, `updated_at`, `version`)
- **Dokumen terkait (RustFS)**: surat resign / berita acara serah terima / surat terminasi (PDF/gambar, maks 5 MB, *magic bytes*).
- **Kebijakan penghapusan data**:
  - `exit_case` & `exit_clearance_item`: **`IMMUTABLE`** setelah `COMPLETED`/`CANCELLED` (dilarang `HARD_DELETE`).
- **Audit log**: pembuatan `exit_case`, setiap update item clearance, `WAIVED`, *override* `HARD_BLOCK`, *instant revocation* akses, dan batal resign wajib masuk `audit_log`.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib `Idempotency-Key` pada pembuatan `exit_case`, penyelesaian item, `override`, penutupan, dan batal resign.
- **Konkurensi**: optimistic locking (`@Version`) pada `exit_case` & `exit_clearance_item`; job pencabutan akses akhir `last_working_day` berjalan **setiap 1 jam** (idempotent, dilindungi **ShedLock**, evaluasi berdasarkan **`site.timezone`** masing-masing `assignment` agar tidak ada celah di `WITA`/`WIT` — `F-MED-05`).
- **Dampak Lock Period**: potongan/kewajiban `amount_deduction` pada *final payroll* tunduk pada lock `payroll_period`/`payroll_run`.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **Modul lain di `hrms`**: terhubung ke `employee` (status `RESIGNED`/`TERMINATED` & `user_account`), `leave` (peringatan saldo negatif & alihkan approval), `payroll` (`HARD_BLOCK` *final payroll* & masa pajak terakhir `P-22`), dan `notification_outbox`.
- **`ess`**: menyediakan `exit-clearance-signoff` untuk Atasan Langsung/`CLIENT_SUPERVISOR` (`H-04`), menonaktifkan pengajuan baru pasca keluar, serta membatasi akun ke mode *read-only* slip gaji (default 90 hari — `P-12`).
- **`openapi` (fase berikutnya)**: event exit dapat memberi sinyal penonaktifan akun di sistem eksternal (`P-18`).

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Validasi aturan komponen *final payroll* (kompensasi akhir PKWT, pesangon/UPMK/UPH, penalti *notice period*) bersama *Senior HR Consultant*.
