# QA Test Scenarios: `hrms/payroll`

- **Modul Acuan**: [`docs/hrms/modules/payroll.md`](../modules/payroll.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-PR-P01** | `BR-PR-01`, `BR-PR-08` | Siklus lengkap `REGULAR` run + `PUBLISH` slip | `DRAFT → CALCULATED → LOCKED → PAID → PUBLISH` slip gaji. | Status berubah sesuai transisi; snapshot tersimpan; slip baru muncul di `ess` **setelah** `PUBLISH`; tercatat di `audit_log`. |
| **TC-PR-P02** | `BR-PR-02` | Prorata & pembulatan `BigDecimal` | Uji karyawan join tengah bulan dengan `WORKING_DAYS`, `FIXED_30_DAYS`, dan perubahan gaji tengah bulan. | Hasil prorata akurat dengan presisi antara 4–6 desimal dan pembulatan akhir `0` desimal (`HALF_UP`). |
| **TC-PR-P03** | `BR-PR-03`, `P-22` | PPh 21 TER (Jan–Nov) dengan agregasi bruto bulanan | Gaji rutin + bonus/THR/`OFF_CYCLE` diterima dalam bulan yang sama. | `Pph21TaxCalculator` menjumlahkan seluruh bruto bulan itu sebelum menentukan tarif TER (naik bila melewati bracket). |
| **TC-PR-P04** | `BR-PR-03`, `P-22` | Rekalkulasi Pasal 17 Desember / masa terakhir resign | Jalankan run Desember (atau run terakhir karyawan resign). | PPh 21 setahun dihitung tarif progresif Pasal 17 (5%–35%) dikurangi total potongan Jan–Nov. |
| **TC-PR-P05** | `BR-PR-03`, `P-22` | Metode `GROSS`, `NETT`, `GROSS_UP`, & `MIX` | Hitung 4 karyawan dengan metode pajak berbeda dalam 1 run. | Tiap metode terhitung benar oleh class terisolasi `hris.hrms.payroll.tax`. |
| **TC-PR-P06** | `BR-PR-06`, `P-17` | `payroll_adjustment` (rapel) & `OFF_CYCLE` run | Buat rapel untuk periode `PAID` sebelumnya (default periode berikut & opsi `OFF_CYCLE`). | Tampil sebagai **baris terpisah** di slip gaji beserta referensi periode asal; histori lama tidak berubah. |
| **TC-PR-P07** | `BR-PR-08`, `P-16` | Export batch PDF slip (*Payroll Only*) | Jalankan export batch PDF untuk 1 klien tanpa `ess`. | PDF tersimpan privat di RustFS dan dapat diunduh terotorisasi. |
| **TC-PR-P08** | `BR-PR-05`, `P-08` | Positif `REOPEN` periode `LOCKED` (belum `PAID`) | Otorisasi resmi `REOPEN` + alasan wajib → hitung ulang → `LOCK` kembali. | Status berubah sesuai alur; `audit_log` mencatat lengkap siapa & alasan `REOPEN`. |
| **TC-PR-P09** | `BR-PR-02`, `P-13`, `P-16` | `pay_date` libur, pembulatan kelipatan Rp 100/1.000, & jadwal rilis slip | Uji `pay_date` jatuh di hari Minggu, pembulatan kelipatan, & `scheduled_publish_at`. | `pay_date` dimajukan ke hari kerja sebelumnya; pembulatan akurat; slip terbit otomatis via ShedLock tepat waktu. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-PR-N01** | `BR-PR-08` | Akses slip `DRAFT` / `CALCULATED` / `LOCKED` di `ess` | Karyawan mencoba buka/unduh slip sebelum `PUBLISH`. | Ditolak `403`/`404`. |
| **TC-PR-N02** | `BR-PR-05`, `P-08` | `REOPEN` periode `PAID` / `CLOSED` | Coba eksekusi `REOPEN` pada run berstatus `PAID`. | Ditolak `409 Conflict` (wajib lewat `payroll_adjustment`). |
| **TC-PR-N03** | `BR-PR-05`, `P-08` | `REOPEN` periode `LOCKED` tanpa alasan | Kirim `REOPEN` dengan `reason` kosong. | Ditolak `400 Bad Request`. |
| **TC-PR-N04** | `BR-PR-07`, `P-11` | Finalisasi *final payroll* saat `exit-clearance` belum selesai | Run `LOCK` untuk karyawan dengan item clearance wajib `OPEN` (tanpa *override*). | Ditolak `409 Conflict` (`HARD_BLOCK`). |
| **TC-PR-N05** | `BR-PR-09` | Dua `REGULAR` run aktif untuk periode & `pay_group` sama | Kirim `POST` buat run reguler kedua. | Ditolak `409 Conflict`. |
| **TC-PR-N06** | §4 (Delete) | Coba `HARD_DELETE` run `LOCKED`/`PAID` | Request `DELETE` permanen. | Ditolak `409 Conflict` (`IMMUTABLE`). |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-PR-E01** | `BR-PR-04`, `P-23` | Pindah `site` / KPP setelah payroll `PAID` | Pindahkan karyawan Jakarta → Surabaya setelah Jan `PAID`. | Snapshot `site_id` & `tax_office_id` pada run Jan tetap Jakarta; export pajak per KPP tetap akurat. |
| **TC-PR-E02** | §5, `C-04` | *Race condition* mutasi harian vs `LOCK` payroll | Approval cuti/absensi berjalan paralel dengan `LOCK` `payroll_period`. | Koordinasi `FOR SHARE` vs `FOR UPDATE` mencegah transaksi masuk periode terkunci tanpa dihitung. |
| **TC-PR-E03** | §5 | Klik ganda / retry `CALCULATE`, `LOCK`, `PUBLISH` | Kirim request ganda dengan `Idempotency-Key` sama. | Tidak ada duplikasi `payroll_line`, slip gaji, maupun notifikasi rilis. |
| **TC-PR-E04** | §6, 4.6 | Privasi email rilis slip 5.000 karyawan | Jalankan `PUBLISH` untuk 5.000 karyawan. | Email dikirim asinkron via `notification_outbox` (*rate-limited* batch), **tanpa nominal gaji** di subject/isi email (hanya *deep link* `ess`). |
| **TC-PR-E05** | §5 | Dialog konfirmasi dampak aksi kritis | Klik **`Lock Payroll`**, **`Reopen`**, atau **`Publish Slip`**. | Custom dialog menampilkan ringkasan dampak (periode, jumlah karyawan, total nominal) & *busy state* (`cursor: wait`). |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-PR-R01** | §2, `C-02` | `CLIENT_SUPERVISOR` / `HR_ADMIN` tanpa izin akses payroll | Akses endpoint `/payroll/runs` atau PDF batch. | Ditolak `403 Forbidden`. |
| **TC-PR-R02** | §2, `C-02` | Isolasi lintas `tenant` / klien (*Konsultan Payroll*) | Staf Klien A mencoba akses `payroll_run` Klien B (menebak PK `BIGINT`). | Ditolak `404`/`403` oleh RBAC & PostgreSQL RLS. |
| **TC-PR-R03** | §2, `P-12` | Eks-karyawan akses slip lewat batas 90 hari (*read-only*) | Unduh slip di hari ke-91 pasca exit. | Ditolak `401`/`403`. |
| **TC-PR-R04** | §2.2 GEMINI | Perataan kolom grid payroll | Buka grid `payroll_line` / rekap run. | Status badge & jumlah karyawan **rata tengah**; nominal uang **rata kanan tanpa simbol mata uang** di sel. |
