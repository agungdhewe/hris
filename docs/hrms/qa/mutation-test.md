# QA Test Scenarios: `hrms/mutation`

- **Modul Acuan**: [`docs/hrms/modules/mutation.md`](../modules/mutation.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-MUT-P01** | `BR-MUT-01` | Mutasi internal *scheduled* masa depan | Jadwalkan mutasi `site`/atasan efektif tgl 1 bulan depan. | Status `SCHEDULED`; data aktif & routing approval belum berubah hingga `effective_date`. |
| **TC-MUT-P02** | `BR-MUT-02` | Pengalihan pengajuan `PENDING` saat `effective_date` | Karyawan punya cuti `PENDING` di Manajer A → mutasi ke Manajer B tercapai. | Antrian `PENDING` berpindah ke Manajer B (+ notifikasi & audit log). |
| **TC-MUT-P03** | `BR-MUT-02` | Mutasi atasan yang memegang antrian bawahan | Mutasi Manajer A ke unit lain saat memegang 5 item `PENDING`. | Seluruh 5 item dialihkan ke pengganti / atasan di atasnya / HR Admin (tidak ada item *orphaned*). |
| **TC-MUT-P04** | `BR-MUT-04` | Pindah klien *outsourcing* tengah bulan | Mutasi dari Klien A ke Klien B efektif tgl 16. | `assignment` terpecah (1–15 Klien A, 16–akhir bulan Klien B); rekap absensi/biaya ter-*split* akurat. |
| **TC-MUT-P05** | `BR-MUT-03` | Mutasi lintas PT (*Group*) | Proses mutasi `CROSS_COMPANY` dari PT A ke PT B. | `employment` PT A ditutup (pajak siap ditutup), `employment` baru dibuat di PT B. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-MUT-N01** | `BR-MUT-05` | Mutasi retroaktif di periode `LOCKED` (tanpa `REOPEN`) | Simpan mutasi dengan `effective_date` bulan `LOCKED`. | Ditolak `409 Conflict`. |
| **TC-MUT-N02** | `BR-MUT-06` | Konflik 2 mutasi `SCHEDULED` | Sudah ada mutasi `SCHEDULED` tgl 15 → buat mutasi lain tgl 10 tanpa batalkan yg tgl 15. | Ditolak `409 Conflict`. |
| **TC-MUT-N03** | `BR-MUT-07` | Mutasi diblokir SP aktif (`BLOCK`) | Karyawan memiliki SP dengan `mutation_effect = BLOCK`. | Ditolak `409 Conflict`. |
| **TC-MUT-N04** | §4 (Delete) | Coba `HARD_DELETE` mutasi `APPLIED` | Request `DELETE` permanen pada mutasi `APPLIED`. | Ditolak `409 Conflict` (`IMMUTABLE`). |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-MUT-E01** | `BR-MUT-05`, `P-23` | Mutasi `site`/KPP setelah payroll `PAID` | Pindahkan karyawan dari Jakarta ke Surabaya setelah bulan Jan `PAID`. | Snapshot `site_id` & `tax_office_id` payroll Jan tetap Jakarta (histori pajak aman). |
| **TC-MUT-E02** | `BR-MUT-02` | Opsi `TETAP_DI_ATASAN_LAMA` untuk `work_date` lama | Aktifkan mode tersebut di `master-policy`; koreksi absensi tgl 10 masih `PENDING` saat mutasi tgl 15. | Item tgl 10 tetap di atasan lama; pengajuan baru setelah tgl 15 ke atasan baru. |
| **TC-MUT-E03** | §5 | Multi-instance job `effective_date` | 2 instance `hrms` aktif tepat saat tanggal efektif tiba. | ShedLock memastikan penerapan hanya berjalan **1 kali**. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-MUT-R01** | §2, `C-02` | `CLIENT_SUPERVISOR` membuat mutasi karyawan | Kirim `POST /mutations`. | Ditolak `403 Forbidden`. |
| **TC-MUT-R02** | `C-02` | Isolasi lintas `tenant` / `company` | `HR_ADMIN` PT A mutasi karyawan PT B. | Ditolak `404`/`403` oleh RBAC & RLS. |
| **TC-MUT-R03** | `BR-MP-05` | Modul `mutation` nonaktif (*Payroll Only*) | Hit API `/mutations`. | Ditolak `403`/`404`. |
