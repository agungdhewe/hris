# QA Test Scenarios: `ess/leave-balance-summary`

- **Modul Acuan**: [`docs/ess/modules/leave-balance-summary.md`](../modules/leave-balance-summary.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ELB-P01** | `BR-ELB-01`, `BR-ELB-02` | Lihat saldo cuti akurat termasuk `reserved` | Submit cuti 2.00 hari (`PENDING`) → buka ringkasan saldo. | Angka `reserved = 2.00`, `available` berkurang 2.00, konsisten 100% dengan `hrms`. |
| **TC-ELB-P02** | `BR-ELB-03` | Rekap kehadiran pada `site` beda zona waktu | Lihat rekap karyawan `site` Makassar (`WITA`). | Jam `IN`/`OUT` tampil dalam `Asia/Makassar` (bukan UTC mentah). |
| **TC-ELB-P03** | `BR-ELB-01` | Ganti perusahaan di *company switcher* (*Group*) | Karyawan pindah PT A → PT B di switcher. | Saldo cuti & rekap kehadiran langsung berganti sesuai `employment_id` PT B. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ELB-N01** | §2 | Manipulasi parameter `employmentId` (IDOR) | Kirim query `?employmentId={id_orang_lain}`. | Ditolak `403 Forbidden` oleh API internal `hrms`. |
| **TC-ELB-N02** | §2 | Akses oleh akun alumni *read-only* pasca exit | Eks-karyawan membuka rekap kehadiran aktif. | Ditolak `403 Forbidden`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ELB-E01** | `BR-ELB-02` | Saldo negatif (*advance leave*) & carry-forward hangus | Tampilkan saldo `-2.00` dan saldo *carry-forward* mendekati `expires_at`. | Badge `ADVANCE_LEAVE` & tanggal hangus tampil jelas. |
| **TC-ELB-E02** | §1 | *Empty state* & *loading state* | Karyawan baru belum memiliki rekap kehadiran. | Menampilkan indikator muat lalu *empty state* ramah. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ELB-R01** | `BR-MP-05` | Mode *Payroll Only* | Modul `leave`/`attendance` nonaktif. | Menu disembunyikan & ditolak `403`/`404`. |
| **TC-ELB-R02** | §2, `C-02` | Isolasi lintas `tenant` | Manipulasi ID menuju `tenant` lain. | Ditolak `403`/`404`. |
