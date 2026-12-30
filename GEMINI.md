# GEMINI.md — Panduan Teknis & Arsitektur HRIS

> Dokumen ini memuat standar teknis, arsitektur, keamanan, dan batasan implementasi untuk sistem HRIS.
> Aturan bisnis, cakupan fitur, dan skenario QA dipisahkan di [`docs/business-rules.md`](docs/business-rules.md).
> Daftar keputusan yang masih ditunda untuk pembahasan tim dicatat di [`docs/pending-decisions.md`](docs/pending-decisions.md).
> Setiap detail yang belum disepakati secara eksplisit ditandai dengan `[TBD / PERLU DISKUSI]`.

---

## 1. Struktur Proyek & Batasan Arsitektur

Sistem dibagi menjadi **3 sub-project terpisah** dengan urutan prioritas pengembangan: **1. `hrms` (kerangka utama)** → **2. `ess` (layanan mandiri agar tidak bottleneck di tim HR)** → **3. `openapi` (fase berikutnya, konektivitas sistem eksternal ke `hrms`)**.

Strategi repository/build: `[TBD / PERLU DISKUSI]`.

| Sub-Project | Peran Teknis | Komunikasi |
| :--- | :--- | :--- |
| `hrms` | *(Prioritas 1)* Core backend & back-office web app (manajemen karyawan, payroll, absensi, shift, cuti, karier, SP, mutasi, exit clearance, master kalender/kebijakan, kompensasi & benefit dasar, audit/versioning, onboarding). | Terhubung ke DB utama (PostgreSQL 18), Redis, RustFS. **Tidak** memanggil `openapi` secara langsung. |
| `ess` | *(Prioritas 2)* Mobile web app (responsive) untuk layanan mandiri karyawan & atasan (pengajuan, approval, absensi, notifikasi, slip gaji, saldo & rekap, delegasi). | *Disepakati (target 5.000 karyawan)*: 1 cluster PostgreSQL 18 dengan pemisahan schema & DB user least-privilege; semua mutasi/validasi kritikal melalui API internal `hrms` (`P-01`). **Tidak** memanggil `openapi` secara langsung. |
| `openapi` | *(Prioritas 3 — Fase Berikutnya)* Gateway integrasi eksternal ke `hrms` (webhook, sinkronisasi pihak ketiga, partner API). | Terpisah dari `hrms` dan `ess`. Berbagi **kontrak data/DTO/event** yang disepakati bersama. |

### Prinsip Pemisahan & Kontrak Data
- `hrms` dan `ess` **dilarang** memiliki dependensi kode langsung ke `openapi`, dan tidak boleh memanggil endpoint `openapi` secara langsung.
- Pertukaran data lintas sub-project menggunakan kontrak DTO/event berversi (mis. modul/artefak kontrak bersama `contracts` — mekanisme packaging & transport `[TBD / PERLU DISKUSI]`: REST internal, message broker, atau outbox table).
- Perubahan breaking pada DTO/event wajib melalui versioning eksplisit (mis. `v1`, `v2`) dan didokumentasikan sebelum diimplementasikan.
- **Pola Transactional Outbox** direkomendasikan untuk publikasi event lintas sub-project agar konsisten dengan transaksi database lokal (`[TBD / PERLU DISKUSI]`: penggunaan outbox vs broker spesifik).

---

## 2. Tech Stack Wajib

| Lapisan | Teknologi | Catatan & Standar |
| :--- | :--- | :--- |
| Bahasa Backend | **Java 25** | Manfaatkan fitur modern Java secara konsisten (lihat bagian 2.1). |
| Framework Backend | **Spring Boot** | Versi minor/patch spesifik yang kompatibel penuh dengan Java 25 `[TBD / PERLU DISKUSI]`. |
| Frontend | **HTML5, Vanilla CSS (responsive), Vanilla JS (ES6+)** | Tanpa framework JS berat; mobile-first khusus `ess`. Konvensi template engine (Thymeleaf / static SPA / server-side fragment) `[TBD / PERLU DISKUSI]`. |
| Database Relasional | **PostgreSQL 18** | Skema, isolasi multi-schema/multi-DB antar sub-project `[TBD / PERLU DISKUSI]`. |
| Cache / Session / Lock | **Redis** | Session/token revocation, caching master data, rate limiting, dan/atau distributed lock (`[TBD / PERLU DISKUSI]`: peran pasti Redis vs DB lock). |
| Object Storage | **RustFS** | Penyimpanan dokumen sensitif (KTP, KK, foto profil, dokumen SP, lampiran izin, slip gaji PDF, dll.). Kompatibilitas S3 API `[TBD / PERLU DISKUSI]`. |
| Database Migration | **Flyway** | Semua perubahan skema wajib melalui file migration berversi; dilarang auto-DDL (`hibernate.ddl-auto=none` atau `validate`). |

### 2.1 Pemanfaatan Fitur Modern Java 25
- Gunakan `record` untuk DTO, request/response payload, value object, dan event contract yang immutable.
- Gunakan `sealed interface` / `sealed class` dengan pattern matching (`switch` expressions exhaustiveness) untuk state machine domain (status approval, tipe pengajuan, hasil kalkulasi payroll, dll.).
- Gunakan **Virtual Threads** untuk workload I/O-bound (query DB, Redis, RustFS) bila kompatibel dengan pool koneksi & library yang dipilih (`[TBD / PERLU DISKUSI]`: konfigurasi sizing pool koneksi DB & pinning check).
- Gunakan `java.time` (`Instant`, `LocalDate`, `LocalDateTime`, `ZonedDateTime`, `ZoneId`) secara ketat; simpan timestamp audit & transaksi dalam UTC (`TIMESTAMPTZ`), dan lakukan konversi zona waktu berdasarkan konfigurasi perusahaan/lokasi kerja (`[TBD / PERLU DISKUSI]`).
- Gunakan `BigDecimal` dengan skala & aturan pembulatan eksplisit untuk semua perhitungan nominal uang/payroll; dilarang memakai `float`/`double`.

### 2.2 Konvensi Frontend (HTML5 / Vanilla CSS / ES6+)
- Gunakan HTML5 semantik dan atribut aksesibilitas dasar (`aria-*`, `label`, fokus keyboard).
- Vanilla CSS dengan CSS Custom Properties (`:root`), layout modern (`flex`/`grid`), serta pendekatan responsive mobile-first terutama untuk `ess`.
- Vanilla JS ES6+ menggunakan ES Modules (`type="module"`), `async/await`, tanpa manipulasi DOM berbasis `innerHTML` untuk data untrusted (gunakan `textContent` / DOM API aman).
- Tidak ada inline script atau inline event handler yang bertentangan dengan Content Security Policy (CSP).

### 2.3 Konvensi Database & Flyway
- Penamaan migration: `V<YYYYMMDDHHMM>__<deskripsi_singkat>.sql` atau sequential `V1__...` (`[TBD / PERLU DISKUSI]`: standar penamaan & pemisahan folder migration per sub-project).
- Migration yang sudah dijalankan di lingkungan bersama **immutable** (tidak boleh diedit; perubahan baru wajib file baru).
- Wajib ada migration terpisah untuk constraint unik/idempotency key, index query utama, dan tabel audit.
- Strategi backup, retention, dan partisi tabel besar (absensi, audit log) `[TBD / PERLU DISKUSI]`.

---

## 3. Standar Keamanan Siber

### 3.1 Autentikasi & Otorisasi (Auth / RBAC)
- **Standar autentikasi (Disepakati — `P-02`)**: **stateful session di Redis** dengan cookie `HttpOnly` + `Secure` + `SameSite=Lax/Strict` (memungkinkan *instant revocation* saat terminasi/insiden & mengurangi risiko pencurian token via XSS), namespace session & idle timeout terpisah untuk `hrms` (lebih ketat) dan `ess`, serta **MFA wajib** untuk role berprivilese tinggi (`HR Admin`, `Payroll Officer`, `System Admin`).
- Terapkan **RBAC** berbasis least privilege dan **data scoping** di sisi server (karyawan hanya dapat mengakses data miliknya; atasan hanya bawahan sesuai struktur organisasi/delegasi aktif; HR/Payroll sesuai cakupan peran & unit/entitas).
- Semua endpoint selain allowlist publik eksplisit wajib terautentikasi (**deny by default**).
- Validasi otorisasi wajib dilakukan di backend untuk setiap request (mencegah IDOR/BOLA); jangan pernah mempercayai `employeeId`/`companyId` dari client tanpa verifikasi terhadap konteks sesi.
- Kredensial password wajib di-hash dengan algoritma adaptif modern (**Argon2id** sebagai rekomendasi utama; BCrypt cost tinggi jika diwajibkan standar library).
- Terapkan rate limiting & temporary lockout pada endpoint login berbasis Redis untuk mitigasi brute force/credential stuffing.

### 3.2 Validasi Input & Kontrak API
- Validasi ketat di batas API (server-side) menggunakan Bean Validation dan aturan bisnis eksplisit (tipe, panjang, format, rentang tanggal, enum valid).
- Tolak field tak dikenal bila sesuai kebijakan keamanan payload.
- Terapkan batas ukuran request body dan batas upload file (ekstensi, MIME type aktual/magic bytes, ukuran maksimum — batas pasti `[TBD / PERLU DISKUSI]`).
- Untuk `openapi`: wajib autentikasi API client (API key/OAuth2/mTLS `[TBD / PERLU DISKUSI]`), signature verification untuk webhook, dan rate limiting berbasis Redis.

### 3.3 Proteksi Injeksi, XSS, & CSRF
- **SQL Injection**: wajib parameterized query / prepared statement / ORM binding; dilarang konkatenasi string SQL dari input pengguna.
- **XSS**: output encoding di server & client; di Vanilla JS gunakan `textContent`/escaping; terapkan header `Content-Security-Policy (CSP)`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, dan `Strict-Transport-Security (HSTS)` di environment HTTPS.
- **CSRF**: wajib aktif untuk autentikasi berbasis cookie (synchronizer token / double-submit + atribut `SameSite`); verifikasi header `Origin`/`Referer` pada endpoint mutasi.
- **Error Handling**: jangan mengekspos stack trace, detail SQL, path internal, atau informasi sensitif pada response API/UI. Gunakan kode error terstruktur dan correlation ID.

### 3.4 Isolasi Akses File & Dokumen Sensitif (RustFS)
- Semua dokumen sensitif (KTP, KK, NPWP, kontrak, SP, foto profil, lampiran medis/izin, slip gaji) disimpan di **bucket privat** RustFS (tidak pernah public read).
- Gunakan **object key acak/non-guessable** (mis. UUID + prefix kategori/tenant), **jangan** gunakan NIK, nama file asli, atau path yang memuat PII langsung.
- Akses download/preview wajib melalui otorisasi backend: streaming proxy terotorisasi atau pre-signed URL berumur pendek (durasi TTL `[TBD / PERLU DISKUSI]`).
- Sanitasi nama file saat ditampilkan/diunduh (`Content-Disposition: attachment` untuk file non-inline, pencegahan path traversal).
- Pemindaian malware/antivirus pada upload dan enkripsi at-rest/key management `[TBD / PERLU DISKUSI]`.

### 3.5 Audit Trail & Logging
- Catat setiap aksi sensitif dan perubahan data kritikal: autentikasi/gagal login, perubahan RBAC, mutasi data karyawan, SP, mutasi jabatan, approval/delegasi, akses/download dokumen sensitif, perubahan master kebijakan, dan seluruh siklus payroll (draft, lock, posting, reopen).
- Minimum atribut audit log: `event_id`, `timestamp` (UTC), `actor_id`, `actor_role`, `impersonator_or_delegate_id` (bila ada), `action`, `entity_type`, `entity_id`, `before_snapshot`/`diff` (dengan masking PII sensitif), `reason`, `ip_address`, `user_agent`, `correlation_id`.
- Audit log bersifat **append-only** (tidak dapat diubah atau dihapus lewat aplikasi normal).
- Dilarang mencatat password, token, secret, API key, isi dokumen, atau data PII penuh (KTP/rekening) ke application log.

### 3.6 Manajemen Secret
- Dilarang menyimpan kredensial DB, Redis, RustFS, signing key, atau API key di source code, file konfigurasi yang di-commit, atau image container.
- Gunakan environment variable atau secret manager terpusat (`[TBD / PERLU DISKUSI]`: Vault, KMS cloud, Docker/K8s Secrets, dll.).
- Rotasi berkala untuk secret/key dan pemisahan penuh secret antar environment (`dev`, `staging`, `prod`).

---

## 4. Transaksi, Idempotency, & Lock Period

### 4.1 Idempotency
- Semua operasi mutasi yang berisiko duplicate submit/retry (clock-in/out, pengajuan cuti/izin, approval, generate/post payroll, endpoint & webhook `openapi`) wajib mendukung **idempotency**.
- Pola wajib: header `Idempotency-Key` (atau business uniqueness key) yang disimpan bersama hash payload & status/response di database (dengan unique constraint) dan/atau Redis sebagai fast-path.
- Konflik kunci yang sama dengan payload berbeda harus ditolak (`409 Conflict` / `422 Unprocessable Entity`).
- TTL penyimpanan idempotency key per jenis operasi `[TBD / PERLU DISKUSI]`.

### 4.2 Transaksi & Konsistensi Data
- Batas transaksi (`@Transactional`) dijaga sependek mungkin; **jangan** memanggil I/O eksternal (RustFS upload, email/push notification, HTTP call) di dalam transaksi database aktif.
- Gunakan optimistic locking (`@Version`) untuk entitas yang dapat diubah bersamaan (saldo cuti, pengajuan, konfigurasi master).
- Gunakan pessimistic lock atau unique constraint + transactional state transition untuk operasi kritikal (approval ganda, pemotongan saldo cuti, eksekusi payroll).

### 4.3 Mekanisme Lock Period (Teknis)
- Status periode (mis. absensi/payroll) wajib divalidasi di **backend service layer** dan diperkuat dengan guard/constraint pada operasi batch.
- Setelah periode berstatus `LOCKED` atau `CLOSED`, seluruh mutasi yang memengaruhi tanggal dalam periode tersebut (koreksi absensi, approval retroaktif, perubahan komponen payroll, mutasi efektif mundur) wajib ditolak secara deterministik kecuali melalui alur reopen resmi berotorisasi dan tercatat di audit log (detail bisnis di [`docs/business-rules.md`](docs/business-rules.md)).
- Untuk menghindari race condition saat proses lock/generate payroll berjalan, gunakan lock eksklusif per `(company_id/entitas, period_id)` (advisory lock PostgreSQL atau Redis distributed lock — pilihan akhir `[TBD / PERLU DISKUSI]`).

---

## 5. Observability, Testing Teknis, & Deployment

- **Observability**: structured JSON logging dengan `correlation_id`/`trace_id`, health check endpoint terpisah (`/health/live`, `/health/ready` tanpa info sensitif), dan metrik dasar HTTP/DB/Redis/RustFS `[TBD / PERLU DISKUSI]`.
- **Testing Teknis**: unit test untuk domain logic (terutama perhitungan payroll, shift lintas hari, overlap, state machine), integration test dengan PostgreSQL/Redis/RustFS (mis. Testcontainers `[TBD / PERLU DISKUSI]`), dan verifikasi migration Flyway dari skema kosong.
- **Konfigurasi Build & CI/CD**: struktur multi-module/multi-repo, containerization, dan pipeline CI/CD `[TBD / PERLU DISKUSI]`.

---

## 6. Bagian Terbuka / Placeholder Diskusi Teknis

> Daftar lengkap item yang masih ditunda dicatat di [`docs/pending-decisions.md`](docs/pending-decisions.md).
> Topologi DB `hrms`–`ess` (`P-01`) dan model auth/sesi (`P-02`) sudah **disepakati**.

1. `[TBD / PERLU DISKUSI]` Strategi repository & build: monorepo multi-module (Maven/Gradle) atau multi-repo terpisah untuk `hrms`, `ess`, `openapi`, dan `contracts`.
2. `[TBD / PERLU DISKUSI]` Arsitektur frontend: server-side rendering (mis. Thymeleaf + Vanilla JS/CSS) vs static HTML/JS/CSS yang memanggil REST API.
3. `[TBD / PERLU DISKUSI]` Konfigurasi multi-tenant / multi-company / multi-zona waktu pada PostgreSQL 18 dan RustFS.
4. `[TBD / PERLU DISKUSI]` *(Fase berikutnya)* Pola komunikasi asinkron `hrms`–`openapi`, standar autentikasi partner, rate limit, dan webhook signing (`P-18`).
5. `[TBD / PERLU DISKUSI]` Keamanan dokumen RustFS (TTL download URL, antivirus scan upload) dan strategi enkripsi data sensitif level kolom (`P-19`).
