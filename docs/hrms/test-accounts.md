# Akun Testing HRMS (Environment `local` / `dev` Only)

> [!CAUTION]
> **PERINGATAN KEAMANAN**: Daftar akun, password statis, serta konfigurasi `app.security.mfa.enforce: false` pada [`application-dev.yml`](../../hrms/src/main/resources/application-dev.yml) **HANYA** untuk keperluan *flight test* di environment `local` / `dev`.
> **WAJIB** mengganti seluruh password dan mengaktifkan kembali `MFA_ENFORCE=true` (`app.security.mfa.enforce: true`) di environment `staging` dan `production`.

---

## Daftar Akun Testing (`DEMO-CORP`)

Seluruh akun di bawah ini di-seed secara idempoten oleh [`DevTestAccountsSeeder`](../../hrms/src/main/java/hris/hrms/auth/service/DevTestAccountsSeeder.java) ketika profile `local` atau `dev` aktif (`app.dev.seed-test-accounts: true`).

| `tenant_code` | `role_code` | `scope_type` | Scope Detail | `username` | `email` | Password (`dev` only) | Status MFA (`dev`) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `DEMO-CORP` | `SYSTEM_ADMIN` | `TENANT` | Seluruh tenant `DEMO-CORP` | `sysadmin` | `sysadmin@example.com` | `TestingHris27$` | Disabled (`mfa_enabled = false`) |
| `DEMO-CORP` | `HR_ADMIN` | `TENANT` | Seluruh tenant `DEMO-CORP` | `budi.hr` | `agung.dhewe@gmail.com` *(seed awal)* | `TestingHris27$` | Disabled (`mfa_enabled = false`) |
| `DEMO-CORP` | `PAYROLL_OFFICER` | `EMPLOYER_COMPANY` | `company_id = 1` (`PT-NUSA`) | `siti.payroll` | `siti.aminah@example.com` | `TestingHris27$` | Disabled (`mfa_enabled = false`) |
| `DEMO-CORP` | `AUDITOR` | `TENANT` | Seluruh tenant `DEMO-CORP` | `auditor.demo` | `auditor.demo@example.com` | `TestingHris27$` | Disabled (`mfa_enabled = false`) |
| `DEMO-CORP` | `MANAGER` | `UNIT` | `company_id = 1`, `unit_id = 3` (`TECH`) | `andi.mgr` | `andi.wijaya@example.com` | `TestingHris27$` | Disabled (`mfa_enabled = false`) |
| `DEMO-CORP` | `UNIT_PIC` | `UNIT` | `company_id = 1`, `unit_id = 3` (`TECH`) | `pic.unit` | `pic.unit@example.com` | `TestingHris27$` | Disabled (`mfa_enabled = false`) |
| `DEMO-CORP` | `CLIENT_SUPERVISOR` | `WORK_COMPANY` | `company_id = 2` (`PT-KLIEN`) | `rina.client` | `rina.kusuma@example.com` | `TestingHris27$` | Disabled (`mfa_enabled = false`) |
| `DEMO-CORP` | `EMPLOYEE` | `OWN` | Data milik sendiri (`dewi.swe`) | `dewi.swe` | `dewi.lestari@example.com` | `TestingHris27$` | Disabled (`mfa_enabled = false`) |

---

## Catatan Pengujian MFA

- Di `application.yml` utama, `app.security.mfa.enforce` bernilai default **`true`** (env: `MFA_ENFORCE`), sehingga role berprivilese tinggi (`SYSTEM_ADMIN`, `HR_ADMIN`, `PAYROLL_OFFICER`) wajib MFA di `staging`/`production`.
- Di `application-dev.yml`, `app.security.mfa.enforce` diset **`false`** agar login ke-8 role di atas dapat langsung masuk ke dashboard tanpa melalui `/mfa/enroll` selama *flight test* lokal.
- Untuk menguji alur QR Code & TOTP MFA secara manual di `dev`, jalankan aplikasi dengan `MFA_ENFORCE=true`.
