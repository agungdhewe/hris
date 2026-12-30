# QA Test Scenarios: `ess/approval-delegation`

- **Modul Acuan**: [`docs/ess/modules/approval-delegation.md`](../modules/approval-delegation.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAD-P01** | `BR-EAD-01` | Buat delegasi valid (7 hari) | Pilih penerima via *searchable combobox*, rentang tanggal & tipe pengajuan → Simpan. | Tersimpan (`201`), penerima delegasi mendapat notifikasi & melihat antrian bertanda `DELEGASI`. |
| **TC-EAD-P02** | `BR-EAD-03` | Cabut delegasi lebih awal | Klik *Cabut Delegasi* → konfirmasi custom dialog. | Status menjadi `REVOKED`; item `PENDING` kembali ke approver asli; tercatat di `audit_log`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAD-N01** | `BR-EAD-02` | *Self-delegation* atau *circular* (`A → B → A`) | Delegasikan ke diri sendiri / bentuk siklus. | Ditolak `400`/`409`. |
| **TC-EAD-N02** | `BR-EAD-02` | Delegasi ke karyawan non-aktif / proses exit | Pilih karyawan berstatus resign/exit. | Ditolak `400`/`409`. |
| **TC-EAD-N03** | `BR-EAD-01` | Durasi melebihi batas (mis. 60 hari vs default 30 hari) | Input rentang 60 hari. | Ditolak `400 Bad Request`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAD-E01** | `BR-EAD-02`, `H-05` | Delegasi berantai (`A → B → C`) | `A` delegasi ke `B`; `B` delegasi ke `C`. | **`C` tidak mewarisi** antrian milik `A`. |
| **TC-EAD-E02** | §5 | Klik ganda buat delegasi | Retry dengan `Idempotency-Key` sama. | Hanya 1 delegasi aktif yang dibuat. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EAD-R01** | §2 | `EMPLOYEE` non-approver akses modul | Hit API `/ess/delegations`. | Ditolak `403 Forbidden`. |
| **TC-EAD-R02** | `BR-EAD-01`, `C-02` | Delegasi lintas `tenant` | Coba delegasikan ke `user` dari `tenant` lain. | Ditolak `403`/`404` oleh RBAC & RLS. |
