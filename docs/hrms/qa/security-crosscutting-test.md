# QA Test Scenarios: Security Cross-Cutting (`hrms`, `ess`, `openapi`)

- **Acuan**: [`GEMINI.md`](../../../GEMINI.md) (§3), [`docs/enkripsi-data.md`](../../enkripsi-data.md), [`docs/review-final-blueprint.md`](../../review-final-blueprint.md) (`F-MED-04`)
- **Status**: Draft (Siap Review)

---

## 1. Autentikasi, Session & Komunikasi Internal

| ID | Rule Ref | Skenario | Aksi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-SEC-01** | `P-02`, `GEMINI §3.1` | MFA wajib untuk role berprivilese tinggi | Login sebagai `HR_ADMIN` / `PAYROLL_OFFICER` / `SYSTEM_ADMIN` tanpa menyelesaikan MFA. | Akses ke endpoint/menu diblokir sampai MFA terverifikasi. |
| **TC-SEC-02** | `P-02`, `GEMINI §3.1` | Rate limiting & lockout login brute force | Kirim 10× password salah berturut-turut dari IP/username sama. | Redis menerapkan rate limit / lockout sementara (`429`/`423`) dan mencatat `LOGIN_FAILED` di `audit_log`. |
| **TC-SEC-03** | `C-01` | Internal JWT/mTLS `ess → hrms` invalid / expired | Kirim request langsung ke API internal `hrms` dengan header identitas polos atau JWT kedaluwarsa. | Ditolak `401`/`403`; header polos tidak pernah dipercaya. |
| **TC-SEC-04** | `C-01`, `P-12` | *Instant session revocation* lintas namespace Redis | Terminasi mendadak user di `hrms` saat session aktif di `hrms` dan `ess`. | Seluruh key pada `user_sessions:{tenantId}:{userId}` terhapus; request berikutnya di kedua app mendapat `401`. |

---

## 2. CSRF, XSS, SQLi & Anti-Mass Assignment

| ID | Rule Ref | Skenario | Aksi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-SEC-05** | `GEMINI §3.3` | CSRF token hilang / invalid pada mutasi | Kirim `POST`/`PUT`/`DELETE` menggunakan cookie session tanpa header `X-CSRF-TOKEN` valid. | Ditolak `403 Forbidden`. |
| **TC-SEC-06** | `GEMINI §2.2, §3.3` | Stored/Reflected XSS pada `template.js` | Simpan nama/alasan berisi `<script>alert(1)</script>` atau `<img src=x onerror=alert(1)>`. | Dirender sebagai teks polos (`textContent`), **tidak** dieksekusi browser; header `CSP` aktif. |
| **TC-SEC-07** | `GEMINI §3.3` | Dynamic `ORDER BY` SQL Injection | Kirim `?sort=created_at;DROP TABLE employee--` pada grid `employee`/`audit_log`. | Ditolak `400` / fallback ke whitelist; tidak pernah masuk konkatenasi SQL. |
| **TC-SEC-08** | `GEMINI §3.2` | Mass assignment field sensitif | Tambahkan `"role_code":"SYSTEM_ADMIN"` atau `"tenant_id":99` ke payload update profil. | Ditolak `400 Bad Request` (DTO `record` eksplisit, tidak *bind* entity JPA). |

---

## 3. Multi-Tenant RLS, RustFS & Enkripsi PII

| ID | Rule Ref | Skenario | Aksi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-SEC-09** | `C-02`, `F-CRIT-01` | RLS dengan `app.tenant_id` kosong (`''`) | Jalankan query pada koneksi HikariCP baru tanpa `SET LOCAL app.tenant_id`. | Tidak error cast `bigint`; mengembalikan 0 baris karena `NULLIF(..., '')::bigint`. |
| **TC-SEC-10** | `P-19`, `H-07` | Upload *spoofed extension* & header proxy RustFS | Upload `.exe` di-rename `.pdf`; unduh file valid dari proxy. | Upload ditolak validasi *magic bytes*; download menyertakan `nosniff`, `CSP: default-src 'none'; sandbox`, `Content-Disposition: attachment`. |
| **TC-SEC-11** | `C-03`, `F-HIGH-05` | Rotasi `FIELD_BLIND_INDEX_KEY` paralel | Saat transisi `v1 → v2`, kirim 2 request paralel membuat karyawan dengan NIK sama. | `pg_advisory_xact_lock` + *dual-lookup* mencegah duplikasi NIK lintas versi kunci. |
| **TC-SEC-12** | `GEMINI §3.5`, `§5` | Anti-bocor secret & PII pada *application log* | Lakukan login, ubah rekening, dan pemicu error `500`. | Log JSON `stdout` hanya memuat `correlation_id`, tanpa password/cookie/token/NIK/NPWP/rekening/nominal gaji. |
