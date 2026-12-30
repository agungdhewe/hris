# QA Test Scenarios: `hrms/audit-versioning`

- **Modul Acuan**: [`docs/hrms/modules/audit-versioning.md`](../modules/audit-versioning.md)
- **Status**: Draft (Siap Review)
- **Prioritas Cakupan v1**: Append-only DB enforcement, masking PII, *unmask* & *bulk export* audit, RLS multi-tenant

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-AUD-P01** | `BR-AUD-02`, `BR-AUD-06` | Mutasi data tercatat atomik dengan atribut lengkap | `HR_ADMIN` mengubah `site_id` karyawan + alasan wajib. | Baris baru muncul di `audit_log` dengan `tenant_id`, `company_id`, `occurred_at` (UTC), `actor_id`, `before_snapshot`/`after_snapshot`, `reason`, `ip_address`, `user_agent`, `correlation_id`. |
| **TC-AUD-P02** | `BR-AUD-04` | Event gagal login tetap tercatat | Masukkan password salah pada `/login`. | Gagal login ditolak (`401`), namun baris `LOGIN_FAILED` tetap tercatat di `audit_log` tanpa menyimpan password. |
| **TC-AUD-P03** | `BR-AUD-04` | Delegasi & eskalasi menyimpan aktor aktual | Delegasi `B` menyetujui cuti milik antrian `A`. | `audit_log` menyimpan `actor_id = B` dan `impersonator_or_delegate_id = A`. |
| **TC-AUD-P04** | `BR-AUD-04` | Audit *unmask* PII & *bulk export* CSV/Excel | `HR_ADMIN` melakukan *unmask* NIK dan export payroll CSV. | Kedua event (`PII_UNMASK`, `BULK_EXPORT`) tercatat lengkap beserta `entity_type`/filter & `correlation_id`. |
| **TC-AUD-P05** | `BR-AUD-04`, §4 | Self-auditing saat `AUDITOR` export `audit_log` | `AUDITOR` mengekspor hasil filter `audit_log`. | File terunduh dan event `AUDIT_EXPORT` otomatis tercatat di `audit_log`. |
| **TC-AUD-P06** | `BR-AUD-06`, §6 | Propagasi `X-Correlation-Id` dari `ess` → `hrms` | Karyawan mengajukan cuti lewat `ess` (HTTP call internal ke `hrms`). | `correlation_id` pada `audit_log` `hrms` sama persis dengan `X-Correlation-Id` request `ess`. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-AUD-N01** | `BR-AUD-01` | Coba `UPDATE`/`DELETE` `audit_log` lewat aplikasi atau DB user `hrms` | Jalankan SQL `UPDATE audit_log ...` atau `DELETE FROM audit_log ...` dengan user aplikasi. | **Ditolak di level PostgreSQL** (permission denied **dan** trigger penolak `UPDATE`/`DELETE`). |
| **TC-AUD-N02** | `BR-AUD-03` | Pastikan tidak ada secret / PII penuh di snapshot | Lakukan perubahan password, API key/MFA, `NIK`, `NPWP`, dan `bank_account_number`. | Snapshot di `audit_log` tidak memuat password/secret/token; `NIK`/`NPWP`/rekening tersimpan dalam bentuk **ter-masking**. |
| **TC-AUD-N03** | `BR-AUD-05` | Aksi sensitif tanpa `reason` | Panggil `REJECT`, `REQUEST_REVISION`, `REOPEN`, atau `override exit-clearance` dengan `reason = ""` / spasi. | Ditolak `400 Bad Request`; transaksi tidak dieksekusi. |
| **TC-AUD-N04** | `BR-AUD-08` | Dynamic `ORDER BY` SQLi pada grid `audit_log` | Kirim `?sort=occurred_at;DELETE FROM audit_log--`. | Ditolak `400 Bad Request` / fallback ke default whitelist. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-AUD-E01** | `BR-AUD-06` | Transaksi bisnis rollback | Trigger error saat menyimpan `employment` setelah hook audit dipanggil. | Karena satu transaksi atomik, baik perubahan `employment` maupun baris `audit_log`-nya ikut **rollback** (tidak ada log palsu). |
| **TC-AUD-E02** | §5 | Retry mutasi dengan `Idempotency-Key` sama | Ulangi `POST /sites` dengan key & payload sama. | Tidak menghasilkan baris `audit_log` duplikat untuk mutasi yang sama. |
| **TC-AUD-E03** | §5 | Aksi pada periode `LOCKED`/`CLOSED` | Percobaan `REOPEN` dan *unmask* slip periode `PAID`. | Tetap tercatat di `audit_log` (audit tidak ikut terblokir *lock period*). |
| **TC-AUD-E04** | §2.2 GEMINI | Grid `audit_log` volume besar (paginasi & filter) | Query 100.000+ baris dengan filter tanggal, `action`, & `correlation_id`. | Filter *collapsible* aktif, paginasi wajib membatasi ukuran halaman, respons tetap cepat via indeks `(tenant_id, occurred_at DESC)`. |

---

## 4. Skenario Peran / RBAC & Isolasi Multi-Tenant

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-AUD-R01** | §2, `C-02` | Isolasi lintas `tenant` pada `audit_log` | `AUDITOR` Tenant A mencari `event_id` milik Tenant B atau memfilter `tenant_id` B. | Kosong / ditolak `404`/`403` oleh aplikasi & PostgreSQL RLS. |
| **TC-AUD-R02** | §2 | `AUDITOR` dibatasi per `company_id` (*Group/Outsourcing*) | `AUDITOR` hanya ditugaskan PT A mencoba membaca log PT B. | Hanya log PT A yang tampil; akses PT B ditolak `403`. |
| **TC-AUD-R03** | §2 | `PAYROLL_OFFICER` mencoba melihat audit modul non-payroll | Request filter `action = LOGIN_FAILED` atau `entity_type = disciplinary`. | Ditolak `403 Forbidden` / disaring ketat ke domain payroll. |
| **TC-AUD-R04** | §2 | `EMPLOYEE` / `CLIENT_SUPERVISOR` akses `audit-versioning` | Coba akses menu/API `/audit-logs`. | Ditolak `403 Forbidden`. |
