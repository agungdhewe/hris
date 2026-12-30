# Modul: Outbound Sync & Dead-Letter (`openapi/outbound-sync`)

- **Status**: Draft (Siap Review — Standar Disiapkan untuk Event Keluar)
- **Versi Cakupan**: Fase 3 (`openapi`, sesuai `P-18`)
- **Pemilik Bisnis**: System Admin / IT Integration
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menangani pengiriman event keluar dari *transactional outbox* ke sistem partner eksternal secara andal menggunakan worker ber-**ShedLock**, penandatanganan **`HMAC-SHA256`**, retry ***exponential backoff***, status **`DEAD_LETTER`**, alerting, serta ***manual replay*** (`P-18`).

### In-Scope
- Worker pengirim outbox (`PENDING → SENT` atau `RETRY → DEAD_LETTER`).
- Retry *exponential backoff* (mis. 1 mnt → 5 mnt → 30 mnt, batas default 5–10×).
- Penandaan **`DEAD_LETTER`** + alert tim teknis + endpoint/aksi ***manual replay***.
- Tanpa wajib Kafka/RabbitMQ di v1 (cukup PostgreSQL outbox + ShedLock).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

- **`SYSTEM_ADMIN`**: dapat memantau status `PENDING`/`DEAD_LETTER` dan memicu ***manual replay*** (tercatat di `audit_log`).
- Tidak ada akses untuk `EMPLOYEE`, `CLIENT_SUPERVISOR`, atau partner lain.

---

## 3. Aturan Bisnis & Validasi

- **`BR-OSY-01` — Exponential Backoff & `DEAD_LETTER` (`P-18`)**: Setiap kegagalan pengiriman (`5xx`/timeout) menaikkan `retry_count` dan menjadwalkan `next_retry_at`. Setelah mencapai batas maksimum (configurable, default 5–10×), status berubah menjadi **`DEAD_LETTER`** (berhenti *looping*) dan memicu alert ke tim teknis.
- **`BR-OSY-02` — Signature & Idempotency**: Setiap request keluar wajib menyertakan `X-Timestamp`, `X-Signature` (`HMAC-SHA256`), `X-Idempotency-Key` tetap sama di setiap retry agar partner dapat melakukan deduplikasi.
- **`BR-OSY-03` — *Manual Replay***: Admin dapat memicu ulang item `DEAD_LETTER` setelah sistem tujuan pulih (mengembalikan ke `PENDING` dengan `retry_count` direset atau dicatat di audit).
- **`BR-OSY-04` — Kredensial Terisolasi**: Secret/API key tujuan hanya dibaca dari **env runtime / Secret Manager** (tidak pernah dicatat di log).

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- Tabel outbox: `id`, `tenant_id`, `company_code`, `target_client_id`, `event_type`, `idempotency_key`, `payload` (tanpa PII sensitif/gaji), `status` (`PENDING`/`SENT`/`DEAD_LETTER`), `retry_count`, `next_retry_at`, `last_error`, `correlation_id`.
- Kebijakan penghapusan: **`IMMUTABLE`** selama aktif (arsip sesuai retensi).

---

## 5. Idempotency, Lock Period & Konkurensi

- Worker wajib dilindungi **ShedLock** (`GEMINI.md` 4.4) agar tidak mengirim event ganda di multi-instance.
- `X-Idempotency-Key` konsisten di semua retry & *manual replay*.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- Meneruskan kontrak event berversi dari `contracts/` (`hris.contracts.v1.*`).

---

## 7. Pertanyaan Terbuka

- Tidak ada pertanyaan terbuka tambahan khusus modul ini.
