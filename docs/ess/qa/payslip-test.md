# QA Test Scenarios: `ess/payslip`

- **Modul Acuan**: [`docs/ess/modules/payslip.md`](../modules/payslip.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EPS-P01** | `BR-EPS-01`, `BR-EPS-02` | Lihat & unduh PDF slip gaji terpublikasi | Buka menu Slip Gaji → pilih bulan `PUBLISHED` → klik Unduh PDF. | PDF terunduh lewat *streaming proxy* ber-header `nosniff`/`sandbox`/`attachment`; tercatat di `audit_log`. |
| **TC-EPS-P02** | `BR-EPS-04` | Tampilan rapel & slip `OFF_CYCLE` | Buka slip yang memuat `payroll_adjustment` & slip `OFF_CYCLE`. | Baris rapel tampil terpisah lengkap dengan periode asal; slip `OFF_CYCLE` berlabel jelas. |
| **TC-EPS-P03** | `BR-EPS-03`, `P-12` | Eks-karyawan akses slip dalam masa *read-only* 90 hari | Login sebagai eks-karyawan di hari ke-30 pasca exit. | Hanya menu Slip Gaji / Dokumen Pajak yang aktif; menu operasional lain diblokir. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EPS-N01** | `BR-EPS-01` | Akses slip `DRAFT` / `CALCULATED` / `LOCKED` | Tebak URL/ID slip run belum `PUBLISH`. | Ditolak `403`/`404`. |
| **TC-EPS-N02** | `BR-EPS-03`, `P-12` | Akses slip pasca batas 90 hari | Login/unduh di hari ke-91 setelah exit. | Ditolak `401`/`403`. |
| **TC-EPS-N03** | §2 | Manipulasi `payslipId` karyawan lain (IDOR) | Ubah ID pada URL *streaming proxy*. | Ditolak `403`/`404`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EPS-E01** | `BR-EPS-03`, `H-06` | *Rehire* — isolasi slip `employment` lama vs baru | Switch antara riwayat `employment` lama & aktif. | Slip tidak tercampur antar `employment_id`. |
| **TC-EPS-E02** | `BR-EPS-05` | Tampilan mobile `< 768px` | Buka detail slip di HP layar kecil. | Layout rapi, nominal rata kanan tanpa simbol mata uang di tabel komponen (atau jelas di header). |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-EPS-R01** | §2, `C-02` | `CLIENT_SUPERVISOR` akses slip karyawan klien | Hit endpoint `/ess/payslips`. | Ditolak `403 Forbidden`. |
| **TC-EPS-R02** | `C-02` | Isolasi lintas `tenant` | Manipulasi `payslipId` milik `tenant` lain. | Ditolak `403`/`404` oleh RBAC & RLS. |
