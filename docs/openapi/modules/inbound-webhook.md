# Modul: Inbound Webhook (`openapi/inbound-webhook`)

- **Status**: Draft (Siap Review — Standar Disiapkan untuk Ekspansi Webhook)
- **Versi Cakupan**: Fase 3 (`openapi`, sesuai `P-18`)
- **Pemilik Bisnis**: System Admin / IT Integration
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menetapkan standar penerimaan *callback*/webhook dari sistem eksternal (bila partner mendorong event secara asinkron ke `openapi`) dengan verifikasi signature **`HMAC-SHA256`**, perlindungan *replay attack*, **`company_code`**, dan idempotency.

### In-Scope
- Verifikasi signature `HMAC-SHA256` (`X-Signature`, `X-Timestamp`, `X-Idempotency-Key`).
- Penerusan aman ke API internal `hrms` (`C-01`).
- *(Catatan: pada v1, mesin absensi dapat langsung memakai REST `POST /api/v1/attendance/logs` di `integration-gateway`.)*

---

## 2. Aktor, Peran & Hak Akses (RBAC)

- Hanya **partner webhook terdaftar** dengan `webhook_secret` aktif (disimpan di Secret Manager / terenkripsi) dan akses ke `company_code` terkait.

---

## 3. Aturan Bisnis & Validasi

- **`BR-IWH-01` — Verifikasi Signature `HMAC-SHA256` (`P-18`)**:
  - Hitung `HMAC-SHA256(secret, X-Timestamp + "." + raw_body)`.
  - Bandingkan dengan **`constant-time comparison`** (`MessageDigest.isEqual`) untuk mencegah *timing attack*.
  - Tolak bila selisih `X-Timestamp` dengan waktu server **`> ±5 menit`** (*anti-replay attack*).
- **`BR-IWH-02` — Wajib `company_code` & `X-Idempotency-Key`**: Validasi `company_code` terhadap scope client; duplikat `X-Idempotency-Key` dengan payload identik mengembalikan `200`/`202` tanpa proses ulang; payload berbeda ditolak `409 Conflict`.
- **`BR-IWH-03` — Penanganan *Out-of-Order***: Event menyertakan timestamp kejadian UTC agar event lama tidak menimpa state yang lebih baru di `hrms`.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- Log penerimaan webhook (`webhook_inbound_log`: `id`, `client_id`, `idempotency_key`, `payload_hash`, `status`, `received_at`, `correlation_id`). Tanpa menyimpan secret.
- Kebijakan penghapusan: *immutable* sampai masa retensi operasional berakhir.

---

## 5. Idempotency, Lock Period & Konkurensi

- Idempotency wajib per `(client_id, X-Idempotency-Key)`.
- Event yang menyentuh periode `LOCKED`/`CLOSED` ditolak atau masuk antrian tinjauan sesuai respons `hrms`.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`hrms`**: seluruh mutasi hasil webhook tetap melalui API internal `hrms`.

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Daftar partner spesifik yang akan menggunakan webhook (selain REST `POST /attendance/logs`).
