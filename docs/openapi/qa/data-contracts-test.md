# QA Test Scenarios: `openapi/data-contracts`

- **Modul Acuan**: [`docs/openapi/modules/data-contracts.md`](../modules/data-contracts.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-DCT-P01** | `BR-DCT-01`, `BR-DCT-02` | Payload valid sesuai `contracts/openapi.yaml` | Kirim request dengan seluruh field wajib (`company_code`, ISO-8601 offset, UUID `Idempotency-Key`). | Lolos validasi skema (`201`/`200`). |
| **TC-DCT-P02** | `BR-DCT-03` | Tambah field opsional pada respons `v1` | Tambahkan field opsional baru di respons. | Partner lama tetap dapat mem-parsing tanpa error. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-DCT-N01** | `BR-DCT-02` | Timestamp tanpa offset zona waktu atau `company_code` kosong | Kirim `"punched_at": "2027-01-10 08:00:00"`. | Ditolak `400 Bad Request`. |
| **TC-DCT-N02** | `BR-DCT-04` | Field tak dikenal pada body mutasi | Tambahkan `"extra_field": "x"`. | Ditolak `400 Bad Request` (`additionalProperties: false`). |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-DCT-E01** | `BR-DCT-02` | Timestamp `punched_at` dalam offset `+07:00` vs `+09:00` vs `Z` | Kirim 3 log dengan zona waktu berbeda untuk `site` Jakarta/Jayapura. | Dikonversi akurat ke UTC (`TIMESTAMPTZ`) di `hrms`. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-DCT-R01** | `BR-DCT-01` | Verifikasi tidak ada PII sensitif di kontrak `v1` | Audit schema `AttendedEmployeeItem` & `ResignedEmployeeItem`. | Tidak mengandung `nik`, `npwp`, `bank_account_number`, maupun nominal gaji. |
