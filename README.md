# HRIS (Human Resource Information System)

Platform HRIS modular untuk skala target **5.000 karyawan**, dirancang dengan pemisahan tegas antara aspek teknis, aturan bisnis, dan keamanan siber.

> **Status Proyek**: Tahap perancangan arsitektur & dokumentasi bisnis (sebelum implementasi kode).

---

## Arsitektur & Prioritas Pengembangan

Sistem dibagi menjadi **3 sub-project terpisah** dengan urutan prioritas berikut:

| Prioritas | Sub-Project | Peran |
| :---: | :--- | :--- |
| **1** | `hrms` | Kerangka utama & back-office HR (manajemen karyawan, onboarding, master kalender/kebijakan, shift, absensi, cuti, karier, mutasi, SP, exit clearance, kompensasi & benefit dasar, payroll, audit log/versioning). |
| **2** | `ess` | Mobile web app (responsive) layanan mandiri karyawan & atasan untuk mengurangi bottleneck input tim HR (pengajuan cuti/izin termasuk telat & pulang cepat, approval & delegasi, absensi, saldo & rekap, slip gaji, notifikasi/pengumuman). |
| **3** | `openapi` | *(Fase berikutnya)* Gateway integrasi eksternal ke `hrms`. Terpisah sepenuhnya; `hrms` dan `ess` **tidak** memanggil `openapi` secara langsung. |

### Keputusan Arsitektur & Keamanan yang Sudah Disepakati
- **Topologi Database (`P-01`)**: 1 cluster **PostgreSQL 18** dengan pemisahan schema & DB user *least-privilege*. `hrms` menjadi *single source of truth*, dan seluruh mutasi/validasi kritikal dari `ess` melalui API internal `hrms`.
- **Autentikasi & Sesi (`P-02`)**: Stateful session di **Redis** dengan cookie `HttpOnly` + `Secure` + `SameSite`, namespace & idle timeout terpisah untuk `hrms` dan `ess`, CSRF protection, hashing password **Argon2id**, rate limiting login, serta **MFA wajib** untuk role berprivilese tinggi (`HR Admin`, `Payroll Officer`, `System Admin`).
- **Absensi Shift Irregular / Lintas Hari**: Toleransi dan aturan lupa tap dapat dikonfigurasi lewat pengaturan (`master-policy`), serta antarmuka absensi menyediakan tombol eksplisit **`IN`** dan **`OUT`** (tanpa auto-toggle).

---

## Tech Stack

- **Backend**: Java 25, Spring Boot
- **Frontend**: HTML5, Vanilla CSS (responsive, mobile-first untuk `ess`), Vanilla JS (ES6+)
- **Database**: PostgreSQL 18 + Flyway Migration
- **Cache / Session / Lock**: Redis
- **Object Storage**: RustFS (dokumen sensitif seperti KTP, KK, foto profil, SP, slip gaji)

---

## Struktur Dokumentasi

```text
.
├── README.md
├── GEMINI.md                  # Panduan teknis, arsitektur, keamanan, & batasan implementasi
└── docs/
    ├── business-rules.md      # Cakupan v1, daftar modul, template modul, aturan bisnis, & QA
    ├── pending-decisions.md             # Daftar keputusan yang ditunda untuk pembahasan tim (P-01 s.d. P-20)
    ├── hrms/
    │   ├── modules/           # Spesifikasi per modul hrms
    │   └── qa/                # Skenario testing per modul hrms
    └── ess/
        ├── modules/           # Spesifikasi per modul ess
        └── qa/                # Skenario testing per modul ess
```

> Folder `docs/openapi/{modules,qa}` diusulkan mengikuti pola yang sama saat fase integrasi eksternal dimulai.

---

## Referensi Utama

- **[`GEMINI.md`](GEMINI.md)** — Standar teknis, pemanfaatan fitur Java 25, konvensi frontend/Flyway, keamanan siber (RBAC, XSS/CSRF/SQLi, isolasi RustFS, audit trail), idempotency, dan lock period.
- **[`docs/business-rules.md`](docs/business-rules.md)** — Brief sistem, daftar modul (`hrms`, `ess`, `openapi`), template wajib dokumen modul, kebijakan bisnis inti lintas sub-project, dan baseline skenario QA (positif, negatif, edge case, RBAC).
- **[`docs/pending-decisions.md`](docs/pending-decisions.md)** — Tracker keputusan bisnis & teknis yang masih perlu dibahas bersama tim (`P-03` s.d. `P-20`).

---

## Alur Dokumentasi Modul

Setiap modul baru wajib dilengkapi dua dokumen:
1. Spesifikasi modul: `docs/<sub-project>/modules/<kode-modul>.md` (mengikuti template 7 bagian di [`docs/business-rules.md`](docs/business-rules.md#3-template-standar-dokumen-per-modul)).
2. Skenario QA modul: `docs/<sub-project>/qa/<kode-modul>-test.md` (mencakup skenario **Positif**, **Negatif**, **Edge Case**, dan **Peran/RBAC**).
