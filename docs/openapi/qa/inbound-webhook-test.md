# QA Test Scenarios: `openapi/inbound-webhook`

- **Modul Acuan**: [`docs/openapi/modules/inbound-webhook.md`](../modules/inbound-webhook.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-IWH-P01** | `BR-IWH-01`, `BR-IWH-02` | Webhook dengan signature & timestamp valid | Kirim webhook dengan `X-Timestamp` sekarang, `X-Signature` valid, `X-Idempotency-Key`, & `company_code`. | Diterima (`200`/`202`) & diteruskan ke `hrms`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-IWH-N01** | `BR-IWH-01` | Signature salah atau body diubah | Modifikasi 1 karakter pada JSON body tanpa ubah `X-Signature`. | Ditolak `401`/`403`. |
| **TC-IWH-N02** | `BR-IWH-01` | *Replay attack* (`X-Timestamp` > 5 menit lalu) | Kirim ulang request valid dari 10 menit lalu. | Ditolak `401`/`403`. |
| **TC-IWH-N03** | `BR-IWH-02` | `X-Idempotency-Key` sama dengan payload berbeda | Kirim UUID sama, isi body beda. | Ditolak `409 Conflict`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-IWH-E01** | `BR-IWH-02`, `BR-IWH-03` | Webhook duplikat & *out-of-order* | Kirim webhook sama 2×; kirim event timestamp lama setelah event baru. | Duplikat diabaikan aman; event lama tidak menimpa data baru. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-IWH-R01** | `BR-IWH-02`, `C-02` | Webhook lintas `company_code` | Client PT A kirim event dengan `company_code=PT_B`. | Ditolak `403 Forbidden`. |
