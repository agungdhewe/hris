# QA Test Scenarios: `hrms/auth-onboarding`

- **Modul Acuan**: [`docs/hrms/modules/auth-onboarding.md`](../modules/auth-onboarding.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-AO-P01** | `BR-AUTH-01`, `BR-AUTH-03` | `Invite User` dari detail karyawan | Buka karyawan tanpa `user_account` → klik `Invite User` → pilih role → kirim. | `user_invitation` `PENDING` tersimpan (`person_id` terisi, `token_hash` SHA-256), email masuk `notification_outbox`, audit `USER_INVITED`. |
| **TC-AO-P02** | `BR-AUTH-01` | Invite non-karyawan (`CLIENT_SUPERVISOR` / `AUDITOR`) | Buat undangan dengan `person_id = NULL` & scope `work_company_id`/`site_id`. | Berhasil (`201`); saat onboarding selesai, `user_account` terbuat tanpa membuat baris `employment`. |
| **TC-AO-P03** | `BR-AUTH-04`, `BR-AUTH-05` | Selesaikan onboarding dengan *strong password* | Buka link token valid → isi `username` & password kuat (`Abc123!@`) → submit. | `user_account` dibuat (Argon2id), tertaut `person_id`, `role_assignment` tersalin, status `ACCEPTED`, audit `USER_ONBOARDED`. |
| **TC-AO-P04** | `BR-AUTH-05` | Onboarding role berprivilese tinggi wajib MFA | Selesaikan onboarding role `PAYROLL_OFFICER`. | Sistem langsung mengarahkan ke setup MFA sebelum akses penuh (`P-02`). |
| **TC-AO-P05** | `BR-AUTH-06` | Lupa & reset password sukses | Submit `tenant_code` + email terdaftar → buka link token → isi password baru kuat. | Pesan netral tampil; token `used_at` terisi; seluruh session Redis `hrms`/`ess` dicabut; audit `PASSWORD_RESET`; redirect `/login?reset=success`. |
| **TC-AO-P06** | `BR-AUTH-02` | *Resend* undangan | Klik *Resend* pada undangan `PENDING`. | Token baru diterbitkan & dikirim via `notification_outbox`; **token lama langsung tidak berlaku**. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-AO-N01** | `BR-AUTH-01` | Duplikat email terdaftar atau undangan `PENDING` | Kirim invite untuk email yang sudah punya `user_account` / masih `PENDING`. | Ditolak `409 Conflict`. |
| **TC-AO-N02** | `BR-AUTH-04` | Password lemah atau mengandung spasi | Uji `"abc12345"`, `"Abcdefgh"`, `"Abc123! "` saat onboarding/reset. | Ditolak `400 Bad Request` oleh backend (walau bypass frontend). |
| **TC-AO-N03** | `BR-AUTH-02` | Token reset kedaluwarsa (> 30 mnt) atau dipakai ulang | Buka link reset kedua kali setelah dipakai. | Ditolak `400`/`410`. |
| **TC-AO-N04** | `BR-AUTH-06` | Anti-*user enumeration* pada lupa password | Kirim email yang tidak terdaftar. | Tetap mengembalikan **pesan netral yang sama** (tidak membocorkan apakah akun/email ada). |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-AO-E01** | `BR-AUTH-05` | 2 user mendaftar dengan `username` sama bersamaan | Dua request `complete` paralel memakai `username` sama. | Validasi unik atomik meloloskan 1; lainnya mendapat `409 Conflict`. |
| **TC-AO-E02** | `BR-AUTH-02` | Tidak ada token mentah/password di DB maupun log | Periksa kolom DB & JSON log aplikasi setelah invite/reset. | DB hanya menyimpan `token_hash` SHA-256 & `password_hash` Argon2id; log bersih. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-AO-R01** | §2 | `HR_ADMIN` mencoba invite role `SYSTEM_ADMIN` | Kirim `POST` undangan dengan `role_code = SYSTEM_ADMIN`. | Ditolak `403 Forbidden`. |
| **TC-AO-R02** | §2, `C-02` | Isolasi lintas `tenant` pada undangan & reset | Admin Tenant A revoke undangan Tenant B. | Ditolak `403`/`404` oleh RBAC & RLS. |
| **TC-AO-R03** | `BR-AUTH-06` | Rate limiting endpoint publik onboarding/reset | Spam request ke `/forgot-password` & `/onboarding`. | Dibatasi Redis (`429 Too Many Requests`). |
