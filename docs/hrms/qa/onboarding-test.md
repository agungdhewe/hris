# QA Test Scenarios: `hrms/onboarding`

- **Modul Acuan**: [`docs/hrms/modules/onboarding.md`](../modules/onboarding.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-OB-P01** | `BR-OB-01`, `BR-OB-02` | Buat *case* dari template & selesaikan semua item wajib | Buat `onboarding_case` → PIC menandai semua item `is_mandatory = true` menjadi `DONE` → tutup kasus. | Status menjadi **`COMPLETED`**; seluruh perubahan tercatat di `audit_log`. |
| **TC-OB-P02** | `BR-OB-01` | Perubahan template tidak merusak *case* aktif | Tambah item baru pada template saat *case* Budi sedang `IN_PROGRESS`. | Item *case* Budi tetap mengikuti *snapshot* saat *case* dibuat. |
| **TC-OB-P03** | `BR-OB-03` | Karyawan batal bergabung | Batalkan `onboarding_case` sebelum `join_date` + alasan wajib. | Status menjadi **`CANCELLED`**, `employment` non-aktif, dan session `user_account` (jika ada) langsung dicabut. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-OB-N01** | `BR-OB-02` | Tutup *case* saat item wajib belum selesai | Klik `COMPLETED` padahal item IT masih `OPEN`. | Ditolak `409 Conflict`. |
| **TC-OB-N02** | `BR-OB-02` | Tandai `WAIVED` atau `CANCELLED` tanpa alasan | Kirim `reason` kosong. | Ditolak `400 Bad Request`. |
| **TC-OB-N03** | §4 (Delete) | Coba `HARD_DELETE` *case* yang sudah `COMPLETED` | Request `DELETE` permanen. | Ditolak `409 Conflict` (`IMMUTABLE`). |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-OB-E01** | §5 | Klik ganda buat `onboarding_case` | Kirim 2 request `POST` dengan `Idempotency-Key` sama. | Hanya 1 `onboarding_case` yang dibuat. |
| **TC-OB-E02** | `BR-OB-01` | *Rehire* karyawan lama | Buat `employment` baru untuk `person` lama → jalankan onboarding. | *Case* baru dibuat untuk `employment_id` baru tanpa menimpa histori onboarding lama. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-OB-R01** | `BR-OB-04` | PIC IT mencoba menutup item milik HR atau melihat gaji | Update `onboarding_task` dengan `owner_role = HR`. | Ditolak `403 Forbidden`; akses gaji/dokumen KTP tetap diblokir. |
| **TC-OB-R02** | `C-02` | Isolasi lintas `tenant` / `company` | `HR_ADMIN` PT A mengakses *case* PT B. | Ditolak `404`/`403` oleh RBAC & RLS. |
| **TC-OB-R03** | `BR-MP-05` | Modul `onboarding` nonaktif (*Payroll Only*) | Hit API `/onboarding`. | Ditolak `403`/`404`. |
