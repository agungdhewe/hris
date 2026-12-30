# QA Test Scenarios: `openapi/integration-gateway`

- **Modul Acuan**: [`docs/openapi/modules/integration-gateway.md`](../modules/integration-gateway.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-IGW-P01** | `BR-IGW-01`, `BR-IGW-02` | Inject log absensi valid dengan OAuth2 + `company_code` | Minta token `attendance:write` → `POST /attendance/logs` + `Idempotency-Key` + `company_code` valid. | Berhasil (`201`), diteruskan ke `hrms` dengan `X-Correlation-Id`. |
| **TC-IGW-P02** | `BR-IGW-01`, `BR-IGW-05` | List karyawan absen & list karyawan resign valid | `GET /attendance/employees?company_code=PT1&site_code=JKT&date=2027-01-10` dan `GET /employees/resigned?company_code=PT1&date=2027-01-10`. | Berhasil (`200`), berpaginasi, tanpa gaji/NIK/NPWP/dokumen sensitif. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-IGW-N01** | `BR-IGW-01` | Hilangkan parameter `company_code` | Panggil ketiga endpoint tanpa `company_code`. | Ditolak `400 Bad Request`. |
| **TC-IGW-N02** | `BR-IGW-02` | Token invalid/expired, scope salah, atau IP di luar whitelist | Kirim token `attendance:read` ke `POST /attendance/logs`, atau dari IP tak terdaftar. | Ditolak `401`/`403`. |
| **TC-IGW-N03** | `BR-IGW-03` | Lampaui rate limit Redis | Kirim burst request melebihi kuota client. | Ditolak **`429 Too Many Requests`** dengan header `Retry-After`. |
| **TC-IGW-N04** | §5 | Inject log absensi pada periode `LOCKED` | Kirim `POST /attendance/logs` untuk tanggal periode `LOCKED`. | Ditolak **`409 Conflict`** dari `hrms`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-IGW-E01** | §5 | Retry `POST /attendance/logs` dengan `Idempotency-Key` sama | Kirim ulang payload identik; lalu kirim ulang dengan payload berbeda. | Payload sama → `DUPLICATE` (1 record saja); payload berbeda → `409 Conflict`. |
| **TC-IGW-E02** | `BR-IGW-04` | `hrms` internal restart / timeout sementara | Putuskan koneksi ke `hrms` saat `POST /attendance/logs`. | Gateway mengembalikan `502`/`503` + `correlation_id` (tanpa stack trace) agar mesin melakukan retry aman. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-IGW-R01** | `BR-IGW-01`, `C-02` | Akses lintas `company_code` / `tenant` | Client PT A mengirim `company_code=PT_B`. | Ditolak `403 Forbidden`. |
| **TC-IGW-R02** | §1 | Larangan panggilan dari `hrms`/`ess` ke `openapi` | Audit dependensi Gradle & konfigurasi jaringan. | Nol dependensi kode & nol panggilan `hrms`/`ess` → `openapi`. |
