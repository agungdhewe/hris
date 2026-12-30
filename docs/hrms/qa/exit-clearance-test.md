# QA Test Scenarios: `hrms/exit-clearance`

- **Modul Acuan**: [`docs/hrms/modules/exit-clearance.md`](../modules/exit-clearance.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EX-P01** | `BR-EX-01`, `BR-EX-02` | Lengkapi semua item clearance & tutup exit | Buat `exit_case` → PIC menandai seluruh item wajib `CLEARED` → tutup `exit_case` & finalisasi *final payroll*. | Status `COMPLETED`; *final payroll* tidak lagi diblokir; masuk `audit_log`. |
| **TC-EX-P02** | `BR-EX-02` | *Override* darurat `HARD_BLOCK` (bila aktif) | Item GA masih `OPEN`; peran khusus (HR Head) melakukan *override* + alasan wajib. | Lolos penutupan/final payroll dengan jejak permanen `override_by` & `override_reason` di `audit_log`. |
| **TC-EX-P03** | `BR-EX-02` | Tandai item spesifik `WAIVED` | Kasus karyawan mangkir: PIC menandai item serah terima `WAIVED` + alasan wajib. | Dianggap selesai untuk syarat `HARD_BLOCK`; tercatat di `audit_log`. |
| **TC-EX-P04** | `BR-EX-04`, `P-12` | Pencabutan akses `ess` & mode *read-only* 90 hari | `last_working_day` selesai (atau klik *Revoke Akses*). | Session aktif di Redis terhapus instan; eks-karyawan hanya dapat melihat/unduh slip gaji & dokumen pajak sendiri selama 90 hari. |
| **TC-EX-P05** | `BR-EX-03` | Batal resign sebelum `COMPLETED` | HR Admin batalkan `exit_case` + alasan wajib. | Status menjadi `CANCELLED`; karyawan tetap `ACTIVE`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EX-N01** | `BR-EX-02` | Tutup exit / finalisasi *final payroll* saat item wajib `OPEN`/`REJECTED` | Coba tutup `exit_case` atau `LOCK` *final payroll* tanpa *override*. | Ditolak `409 Conflict` (`HARD_BLOCK`). |
| **TC-EX-N02** | `BR-EX-02` | `WAIVED` atau *override* tanpa alasan | Kirim `reason` kosong/spasi. | Ditolak `400 Bad Request`. |
| **TC-EX-N03** | `BR-EX-02` | *Override* oleh `HR_ADMIN` biasa atau saat toggle nonaktif | Coba eksekusi endpoint *override*. | Ditolak `403 Forbidden`. |
| **TC-EX-N04** | §4 (Delete) | Coba `HARD_DELETE` `exit_case` | Request `DELETE` permanen. | Ditolak `409 Conflict` (`IMMUTABLE`). |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EX-E01** | `BR-EX-04`, `P-12` | Karyawan keluar dari PT A tapi masih aktif di PT B (*Group*) | Selesaikan `exit_case` PT A. | Akses PT A dicabut, sementara `user_account` tetap dapat mengakses PT B di `ess`. |
| **TC-EX-E02** | `BR-EX-05` | Karyawan keluar saat masih memegang approval `PENDING` | Tutup `last_working_day` saat ada 3 item `PENDING` bawahan. | Seluruh 3 item dialihkan ke pengganti / atasan di atasnya / HR Admin; delegasi aktifnya otomatis berakhir. |
| **TC-EX-E03** | `BR-EX-06`, `H-02` | Karyawan keluar dengan saldo cuti *advance* (`-2.00`) | Buka *final payroll* karyawan terkait. | Sistem menampilkan peringatan potongan/waive saldo cuti negatif `-2.00` hari. |
| **TC-EX-E04** | `BR-EX-01` | Checklist `Perusahaan Klien` pada *outsourcing* | Buat `exit_case` untuk karyawan penempatan Klien A. | Item `Perusahaan Klien` muncul otomatis & dapat di-sign-off `CLIENT_SUPERVISOR` lewat `ess`. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EX-R01** | §2 | PIC IT menutup item milik Finance | Update `exit_clearance_item` dengan `owner_role = FINANCE`. | Ditolak `403 Forbidden`. |
| **TC-EX-R02** | §2, `H-04` | `CLIENT_SUPERVISOR` sign-off item klien lain | Supervisor Klien A sign-off item milik Klien B di `ess`. | Ditolak `403 Forbidden`. |
| **TC-EX-R03** | `BR-MP-05` | Modul `exit-clearance` nonaktif (*Payroll Only*) | Hit API `/exit-clearance`. | Ditolak `403`/`404`. |
