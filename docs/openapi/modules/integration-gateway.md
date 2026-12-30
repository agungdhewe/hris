# Modul: Integration Gateway (`openapi/integration-gateway`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Fase 3 — `openapi`, sesuai `P-18`)
- **Pemilik Bisnis**: System Admin / IT Integration
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menjadi pintu masuk tunggal (*API Gateway*) bagi seluruh sistem eksternal ke HRIS (`hrms`), menangani autentikasi **`OAuth2 Client Credentials`**, **IP Allowlist *configurable*** (opsi mTLS), **rate limiting Redis**, validasi wajib parameter **`company_code`**, serta penerusan aman ke API internal **`hrms`** (mTLS / signed short-lived internal JWT).

### In-Scope (v1)
- Endpoint **`POST /api/v1/attendance/logs`** (inject absensi mesin sidik jari/face).
- Endpoint **`GET /api/v1/attendance/employees`** (list karyawan absen per `company_code` + `site_code` + `date`).
- Endpoint **`GET /api/v1/employees/resigned`** (list karyawan resign per `company_code` + `date`).
- Auth `OAuth2 Client Credentials` (JWT TTL 5–15 menit), scope ketat, IP Allowlist *configurable*, rate limiting Redis (`429` + `Retry-After`), dan logging terstruktur (`X-Correlation-Id`).

### Out-of-Scope (v1)
- Pemanggilan langsung dari `hrms`/`ess` ke `openapi` (dilarang keras oleh arsitektur).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

| Peran / Client | Scope Minimum | Cakupan Data |
| :--- | :--- | :--- |
| **Client Mesin Absensi** | `attendance:write` | Terbatas pada `tenant_id`, `allowed_company_ids`, & `device_id` terdaftar. |
| **Client Operasional / ERP** | `attendance:read` / `exit:read` | Terbatas pada `tenant_id` & `allowed_company_ids` (tanpa gaji/NIK/NPWP/dokumen sensitif). |

---

## 3. Aturan Bisnis & Validasi

- **`BR-IGW-01` — Wajib `company_code` (`P-18`, `F-CRIT-05`)**: Seluruh 3 endpoint v1 wajib menyertakan parameter **`company_code`** yang divalidasi server-side terhadap `tenant_id` dan `allowed_company_ids` milik API client (gagal → `403 Forbidden`). Pada skenario *outsourcing*: `/attendance/employees` mencocokkan `work_company_id` bila tipe `company` adalah `CLIENT` (dan `employer_company_id` bila `INTERNAL`); `/employees/resigned` mencocokkan `employer_company_id` (dan dapat diakses klien untuk berakhirnya penempatan `work_company_id` miliknya).
- **`BR-IGW-02` — OAuth2 & IP Allowlist**: Access token berumur pendek (5–15 menit) dengan scope ketat per endpoint. IP Allowlist aktif default untuk server ber-IP statis dan *configurable* per client (opsi **mTLS** untuk IP dinamis).
- **`BR-IGW-03` — Rate Limiting Redis**: Batas request *configurable* per `client_id` & per endpoint (mis. `POST /attendance/logs` mengizinkan *burst* pagi lebih tinggi dibanding `GET` list). Melewati batas → **`429 Too Many Requests`** + `Retry-After`.
- **`BR-IGW-04` — Komunikasi ke `hrms`**: Meneruskan request ke API internal `hrms` memakai **mTLS / signed short-lived internal JWT** + `X-Correlation-Id` (selaras `C-01`). Dilarang meneruskan token partner mentah atau menulis langsung ke schema `hrms`.
- **`BR-IGW-05` — Anti Data Sensitif**: Respons `openapi` dilarang mengembalikan `NIK`, `NPWP`, rekening, nominal gaji, isi SP, atau stack trace/SQL error.

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- **Data gateway** *(bila perlu schema `openapi` terpisah)*: `api_client` (`client_id`, `secret_hash`, `tenant_id`, `allowed_company_codes`, `scopes`, `allowed_ips`, `rate_limit_config`, `is_active`), `integration_request_log` (ringkas tanpa payload PII).
- **Kebijakan penghapusan data**: `api_client` = **`NON_AKTIF`**; log integrasi mengikuti retensi operasional `[TBD / PERLU DISKUSI]`.
- **Audit log**: perubahan kredensial/scope/IP allowlist `api_client` serta akses anomali (`401`/`403`/`429`) dicatat lengkap dengan `correlation_id`.

---

## 5. Idempotency, Lock Period & Konkurensi

- **Idempotency**: wajib header `Idempotency-Key` (UUID) pada `POST /api/v1/attendance/logs`.
- **Dampak Lock Period**: inject log absensi pada tanggal `LOCKED`/`CLOSED` ditolak `409 Conflict` oleh `hrms`.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- **`contracts/openapi.yaml`**: *Single Source of Truth* spesifikasi endpoint, payload, status code, dan error response.
- **`hrms`**: memproses log & query melalui API internal yang diautentikasi.

---

## 7. Pertanyaan Terbuka

- `[TBD / PERLU DISKUSI]` Nilai default angka rate limit per `client_id` / endpoint saat beban puncak pagi 5.000 karyawan.
