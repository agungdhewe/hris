# QA Test Scenarios: `hrms/leave`

- **Modul Acuan**: [`docs/hrms/modules/leave.md`](../modules/leave.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-LV-P01** | `BR-LV-01` | Tambah `leave_type` dinamis | HR membuat *Cuti Haji* (`NON_QUOTA_PAID`, `CALENDAR_DAYS`, `require_attachment = true`). | Tersimpan dan langsung tersedia di form pengajuan `ess` tanpa ubah kode. |
| **TC-LV-P02** | `BR-LV-02` | Siklus *reserve* → *deduct* saldo | Saldo 5.00; submit cuti 2.00 → `APPROVED`. | Saat `PENDING`: `reserved = 2.00`, `available = 3.00`. Saat `APPROVED`: `used = 2.00`, `reserved = 0.00`; ledger tercatat lengkap. |
| **TC-LV-P03** | `BR-LV-04` | Kombinasi valid izin telat + pulang cepat & cuti ½ hari | Ajukan telat + pulang cepat di tanggal sama; lalu cuti ½ hari awal + pulang cepat di tanggal lain. | Keduanya diterima (`201`) sesuai matriks `P-04`. |
| **TC-LV-P04** | `BR-LV-03` | Cuti *advance* dalam batas `max_negative_days` | Saldo 1.00; `allow_negative_balance = true`, `max_negative_days = 3.00`; ajukan cuti 3.00 hari. | Lolos dengan badge **`ADVANCE_LEAVE`** (saldo menjadi `-2.00`); saat accrual `+12.00` masuk, saldo menjadi **`10.00`**. |
| **TC-LV-P05** | `BR-LV-05` | Alur `Minta Revisi` (`REQUEST_REVISION` → `NEED_REVISION`) | Atasan klik `Minta Revisi` + alasan → karyawan perbaiki → submit ulang → `APPROVED`. | Status `NEED_REVISION` mengunci tanggal & saldo; setelah disubmit ulang kembali `PENDING` lalu `APPROVED`. |
| **TC-LV-P06** | `BR-LV-06` | `BACKDATE` dalam batas & eskalasi `OVERDUE` | Ajukan izin H-2 (batas 3 hari kerja); biarkan SLA lewat. | Muncul badge `BACKDATE`; saat SLA lewat berubah `OVERDUE`, kirim reminder, dan eskalasi ke penerima checklist (`ACTIONABLE_APPROVE`). |
| **TC-LV-P07** | `BR-LV-08` | Pembatalan cuti `APPROVED` sebelum hari-H | Karyawan ajukan batal cuti → atasan approve. | Status menjadi `CANCELLED`; saldo `used` dikembalikan lewat ledger `REVERSAL`. |
| **TC-LV-P08** | `BR-LV-01`, `BR-LV-06` | `BY_SHIFT_SCHEDULE` vs `CALENDAR_DAYS` & multi-level approval (2 level) | Ajukan cuti tahunan (shift) & cuti melahirkan (kalender) >3 hari. | Jumlah hari dihitung akurat sesuai basis; item melewati level 1 & level 2 sebelum `APPROVED`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-LV-N01** | `BR-LV-02` | Pengajuan melebihi saldo (tanpa *advance*) | Saldo `available = 1.00`, `allow_negative_balance = false`, ajukan 2.00 hari. | Ditolak `400`/`422`. |
| **TC-LV-N02** | `BR-LV-03` | Cuti *advance* melewati `-max_negative_days` | `max_negative_days = 3.00`, saldo `0.00`, ajukan 4.00 hari. | Ditolak `400`/`422`. |
| **TC-LV-N03** | `BR-LV-04` | Overlap status `PENDING`/`APPROVED`/`NEED_REVISION` | Ajukan cuti 11–13 Jan saat ada cuti `PENDING` atau `NEED_REVISION` 10–12 Jan. | Ditolak `409 Conflict` dengan keterangan bentrok status. |
| **TC-LV-N04** | `BR-LV-04` | Kombinasi matriks dilarang (`P-04`) | Cuti penuh + izin telat; atau cuti ½ hari awal + izin telat; atau 2 izin telat di tanggal sama. | Semua ditolak `409 Conflict`. |
| **TC-LV-N05** | `BR-LV-07` | *Self-approval*, *self-delegation*, *circular*, & delegasi ke karyawan exit | Atur `A → A`, `A → B` & `B → A`, atau delegasi ke karyawan berstatus resign/exit. | Semua ditolak `400`/`409`. |
| **TC-LV-N06** | `BR-LV-05` | `REQUEST_REVISION` / `REJECT` tanpa alasan | Kirim alasan kosong/spasi. | Ditolak `400 Bad Request`. |
| **TC-LV-N07** | §5 | Submit/approve/batal di periode `LOCKED` | Ajukan cuti *backdate* atau batal cuti pada periode `LOCKED`/`PAID`. | Ditolak `409 Conflict`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-LV-E01** | `BR-LV-02` | *Race condition* saldo (2 pengajuan paralel) | Saldo 2.00; kirim 2 request cuti 2.00 hari di tanggal berbeda pada milidetik sama. | `SELECT ... FOR UPDATE` + DB `CHECK` menjamin hanya **1 yang sukses**; lainnya ditolak saldo kurang. |
| **TC-LV-E02** | `BR-LV-05`, `H-05` | `NEED_REVISION` tidak pernah direvisi | Lewatkan batas waktu revisi (3 hari kerja / cutoff). | Job ber-ShedLock mengubah status menjadi **`EXPIRED`**; tanggal & saldo `reserved` kembali terbuka. |
| **TC-LV-E03** | `BR-LV-07`, `H-05` | *Chain / transitive delegation* (`A → B → C`) | `A` mendelegasikan ke `B`; `B` mendelegasikan ke `C`. | **`C` tidak mewarisi** antrian `A`; antrian `A` kembali ke `A` atau eskalasi. |
| **TC-LV-E04** | `BR-LV-07` | Delegasi berakhir saat item masih `PENDING` | Tanggal `end_date` delegasi lewat sebelum item diputus. | Item `PENDING` otomatis kembali ke approver asli; aksi yang *sudah* diputus tetap mencatat `acted_by` + `delegated_from`. |
| **TC-LV-E05** | `BR-LV-09` | Mutasi atasan saat ada pengajuan `PENDING` | `effective_date` mutasi Budi (Manajer A → Manajer B) tercapai. | Item `PENDING` berpindah ke Manajer B sesuai setting `master-policy` (`P-09`) + notifikasi & audit. |
| **TC-LV-E06** | `BR-LV-06` | `BACKDATE` mendekati cutoff payroll | Submit `BACKDATE` saat sisa waktu ke cutoff 6 jam (SLA normal 2 hari kerja). | Start SLA dari `submitted_at`, namun `sla_due_at` efektif dipotong ke waktu cutoff payroll. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-LV-R01** | §2 | Approve pengajuan bawahan orang lain | Manajer B mencoba approve item milik bawahan Manajer A (tanpa delegasi/eskalasi). | Ditolak `403 Forbidden`. |
| **TC-LV-R02** | §2 | `EMPLOYEE` ubah saldo atau batal cuti `APPROVED` lewat hari-H | Hit endpoint `adjustment` atau batal cuti lewat hari-H. | Ditolak `403 Forbidden`. |
| **TC-LV-R03** | §2, `C-02` | Isolasi lintas `tenant` & `company` | `HR_ADMIN` PT A mengakses pengajuan/lampiran PT B. | Ditolak `404`/`403` oleh RBAC & PostgreSQL RLS. |
| **TC-LV-R04** | `BR-MP-05` | Modul `leave` nonaktif (*Payroll Only*) | Hit API `/leaves` saat `module_toggle` off. | Ditolak `403`/`404`. |
