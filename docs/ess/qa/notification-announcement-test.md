# QA Test Scenarios: `ess/notification-announcement`

- **Modul Acuan**: [`docs/ess/modules/notification-announcement.md`](../modules/notification-announcement.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ENA-P01** | `BR-ENA-01` | Terima notifikasi & tandai dibaca lintas perangkat | Buka notifikasi di HP → tandai dibaca → buka di desktop. | Badge *unread* berkurang & tetap *read* di desktop (`ess_notification_read_state`). |
| **TC-ENA-P02** | `BR-ENA-02` | *Deep link* notifikasi rilis slip gaji | Klik notifikasi *"Slip gaji Jan 2027 sudah tersedia"*. | Mengarah ke `ess/payslip` terautentikasi; notifikasi/email **tidak** memuat nominal gaji. |
| **TC-ENA-P03** | `BR-ENA-03` | Pengumuman sesuai target `site`/unit | Kirim pengumuman khusus `site` Jakarta. | Karyawan Jakarta melihatnya; karyawan Surabaya tidak melihatnya. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ENA-N01** | `BR-ENA-03` | Akses pengumuman bukan target unit/company | Tebak `announcementId` unit/company lain. | Ditolak `403`/`404`. |
| **TC-ENA-N02** | `BR-ENA-02` | Verifikasi tidak ada PII/nominal di payload notifikasi | Inspeksi respons notifikasi rilis slip & hasil pengajuan sakit. | Tidak memuat nominal gaji, NIK, NPWP, atau diagnosis medis. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ENA-E01** | §5 | Klik *mark-as-read* ganda paralel | 2 request `POST` *mark-as-read* bersamaan. | Idempotent (`ON CONFLICT DO NOTHING`), tanpa error `500`. |
| **TC-ENA-E02** | `BR-ENA-03` | Retry event `notification_outbox` | Worker retry kirim notifikasi yang sama. | Tidak muncul baris notifikasi duplikat di kotak masuk. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ENA-R01** | §2 | Akun alumni *read-only* pasca exit | Lihat kotak masuk notifikasi. | Pengumuman internal tidak tampil; hanya info slip/pajak pribadi. |
| **TC-ENA-R02** | `C-02` | Isolasi lintas `tenant` | Akses `notification_ref_id` milik `tenant` lain. | Ditolak `403`/`404` oleh RBAC & RLS. |
