# QA Test Scenarios: `openapi/outbound-sync`

- **Modul Acuan**: [`docs/openapi/modules/outbound-sync.md`](../modules/outbound-sync.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-OSY-P01** | `BR-OSY-02` | Pengiriman event sukses | Partner merespons `200 OK`. | Status berubah `SENT`; header `X-Signature`, `X-Timestamp`, `X-Idempotency-Key` lengkap. |
| **TC-OSY-P02** | `BR-OSY-03` | *Manual replay* dari `DEAD_LETTER` | Setelah partner pulih, `SYSTEM_ADMIN` tekan *Replay*. | Status kembali `PENDING`, terkirim `SENT`, & tercatat di `audit_log`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-OSY-N01** | `BR-OSY-01` | Partner error terus-menerus hingga batas retry | Simulasikan `500`/timeout sebanyak batas max retry. | Status berpindah ke **`DEAD_LETTER`**, berhenti retry otomatis, dan memicu alert teknis. |
| **TC-OSY-N02** | `BR-OSY-04` | Secret tidak bocor di log | Periksa log JSON saat error timeout. | `webhook_secret`/API key tidak pernah tertulis di `last_error` maupun log. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-OSY-E01** | §5 | Multi-instance worker outbox | 2 instance `openapi` berjalan bersamaan. | ShedLock mencegah pengiriman ganda; `X-Idempotency-Key` identik di setiap retry. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-OSY-R01** | §2 | Non-admin mencoba *manual replay* | Hit endpoint replay dengan role biasa. | Ditolak `403 Forbidden`. |
