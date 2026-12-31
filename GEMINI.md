# GEMINI.md — Panduan Teknis & Arsitektur HRIS

> Dokumen ini memuat standar teknis, arsitektur, keamanan, dan batasan implementasi untuk sistem HRIS.
> Aturan bisnis, cakupan fitur, dan skenario QA dipisahkan di [`docs/business-rules.md`](docs/business-rules.md).
> Daftar keputusan yang masih ditunda untuk pembahasan tim dicatat di [`docs/pending-decisions.md`](docs/pending-decisions.md).
> Setiap detail yang belum disepakati secara eksplisit ditandai dengan `[TBD / PERLU DISKUSI]`.

---

## 1. Struktur Proyek & Batasan Arsitektur

Sistem dibagi menjadi **3 sub-project terpisah** dengan urutan prioritas pengembangan: **1. `hrms` (kerangka utama)** → **2. `ess` (layanan mandiri agar tidak bottleneck di tim HR)** → **3. `openapi` (fase berikutnya, konektivitas sistem eksternal ke `hrms`)**.

Strategi repository/build *(Disepakati)*: **Monorepo multi-module dengan Gradle (Groovy DSL: `build.gradle`, `settings.gradle`)** (`contracts/`, `hrms/`, `ess/`, dan nanti `openapi/`). Semua build & test berjalan lewat Gradle Wrapper (`./gradlew` di Ubuntu/macOS, `gradlew.bat` di Windows), dengan `gradlew` executable (`+x`) dan `.gitattributes` menjaga line ending `LF`. Dilarang hardcode path OS-spesifik (`\`/`/`); gunakan `Path.of(...)`. Setiap aplikasi tetap menghasilkan artifact/container terpisah saat deploy (DB user & Redis namespace masing-masing).

| Sub-Project / Modul | Root Package Java | Peran Teknis | Komunikasi |
| :--- | :--- | :--- | :--- |
| `contracts` | `hris.contracts` | Modul kontrak data/DTO/event `record` berversi (`hris.contracts.v1.*`) dan `contracts/openapi.yaml` (fase berikutnya). | Dependensi compile-time bersama; tidak berisi logika aplikasi/DB. |
| `hrms` | `hris.hrms` | *(Prioritas 1)* Core backend & back-office web app (manajemen karyawan, payroll, absensi, shift, cuti, karier, SP, mutasi, exit clearance, master kalender/kebijakan, kompensasi & benefit dasar, audit/versioning, onboarding). | Terhubung ke DB utama (PostgreSQL 18), Redis, RustFS. **Tidak** memanggil `openapi` secara langsung. |
| `ess` | `hris.ess` | *(Prioritas 2)* Mobile web app (responsive) untuk layanan mandiri karyawan & atasan (pengajuan, approval, absensi, notifikasi, slip gaji, saldo & rekap, delegasi). | *Disepakati (target 5.000 karyawan)*: 1 cluster PostgreSQL 18 dengan pemisahan schema & DB user least-privilege; semua mutasi/validasi kritikal melalui API internal `hrms` (`P-01`). **Tidak** memanggil `openapi` secara langsung. |
| `openapi` | `hris.openapi` | *(Prioritas 3 — Fase Berikutnya)* Gateway integrasi eksternal ke `hrms` (webhook, sinkronisasi pihak ketiga, partner API). | Terpisah dari `hrms` dan `ess`. Berbagi **kontrak data/DTO/event** yang disepakati bersama. |

### Prinsip Pemisahan & Kontrak Data
- `hrms` dan `ess` **dilarang** memiliki dependensi kode langsung ke `openapi`, dan tidak boleh memanggil endpoint `openapi` secara langsung.
- Pertukaran data lintas sub-project menggunakan kontrak DTO/event berversi (mis. modul/artefak kontrak bersama `contracts` — mekanisme packaging & transport `[TBD / PERLU DISKUSI]`: REST internal, message broker, atau outbox table).
- Perubahan breaking pada DTO/event wajib melalui versioning eksplisit (mis. `v1`, `v2`) dan didokumentasikan sebelum diimplementasikan.
- **Pola Transactional Outbox** direkomendasikan untuk publikasi event lintas sub-project agar konsisten dengan transaksi database lokal (`[TBD / PERLU DISKUSI]`: penggunaan outbox vs broker spesifik).

### Model Multi-Tenant, Multi-Company & Modularitas *(Disepakati — Fondasi 4 Skenario)*
Satu codebase/sistem wajib mampu mendukung **4 skenario implementasi**: (1) 1 perusahaan, (2) group lintas perusahaan, (3) perusahaan outsourcing (penempatan ke beberapa klien), dan (4) konsultan payroll (*Payroll Only*).

- **Hierarki isolasi**: `tenant` (batas isolasi tertinggi pelanggan/grup/konsultan) → `company` (entitas hukum/klien, mis. tipe `INTERNAL` atau `CLIENT`) → **`site`** (kantor pusat/cabang/toko/lokasi kerja, dengan `is_head_office`, kota, **`timezone` IANA**, dan referensi **UMK** bila relevan) → **`tax_office`** (lokasi pelaporan pajak/KPP, `npwp_branch`, `nitku`; beberapa `site` dalam 1 kota dapat berbagi `tax_office` yang sama, default mengikuti `tax_office` Kantor Pusat bila tidak di-override — `P-23`).
- **Pemisahan data karyawan 3 lapis** *(wajib sejak desain skema awal)*:
  - `person`: identitas unik orang (nama, NIK, kontak, dokumen pribadi).
  - `employment`: hubungan kerja resmi dengan `employer_company_id` (kontrak, gaji/payroll, pajak/BPJS).
  - `assignment`: penempatan kerja aktif pada `work_company_id` / klien dan **`site_id`** (unit, jabatan, lokasi, shift, atasan).
- **Modularitas & *Feature Flags / Module Toggle***: modul `payroll` harus dapat berjalan *standalone* (hanya bergantung pada master karyawan & kompensasi minimal, dengan input absensi via import/rekap) tanpa memaksa modul HR lain atau `ess` aktif.
- **Isolasi & UI adaptif**: setiap query, RBAC (*data scoping*), audit log, dan object key RustFS wajib terikat `tenant_id` (dan `company_id` sesuai hak akses). Pada UI, jika `tenant` hanya memiliki 1 `company`, pemilih perusahaan/klien disembunyikan agar UX tetap sederhana.
- **Catatan**: fondasi skema & *feature toggle* disiapkan sejak awal, sedangkan pengembangan UI & QA khusus tiap skenario dilakukan bertahap (prioritas skenario pertama & detail multi-`employment`/pajak: lihat `docs/pending-decisions.md` `P-21`).

---

## 2. Tech Stack Wajib

| Lapisan | Teknologi | Catatan & Standar |
| :--- | :--- | :--- |
| Bahasa Backend | **Java 25** | Manfaatkan fitur modern Java secara konsisten (lihat bagian 2.1). |
| Framework Backend | **Spring Boot** | Versi minor/patch spesifik yang kompatibel penuh dengan Java 25 `[TBD / PERLU DISKUSI]`. |
| Frontend | **Thymeleaf Shell (Hybrid) + HTML5, Bootstrap 5.3+ & Bootstrap Icons (aset lokal CSP-safe di `static/css/vendor/` dan `static/js/vendor/`), Vanilla CSS override (`app.css`), dan Vanilla JS ES6+ Modular** | *Disepakati (pola 1-ke-1)*: Thymeleaf merender *shell* awal (`login`, `error`, `index`, CSRF meta, menu RBAC & *feature toggle*); seluruh konten menu menggunakan `<template data-tpl="...">` terpisah dari JS + `fetch()` JSON. Tanpa framework JS eksternal seperti React/Vue/Angular; **CDN eksternal dilarang** karena CSP `SecurityConfig` membatasi `default-src`/`script-src`/`style-src`/`font-src` ke `'self'`. Mobile-first khusus `ess`. |
| Database Relasional | **PostgreSQL 18** | *Disepakati (`P-01`)*: 1 cluster PostgreSQL 18, schema `hrms` & `ess` terpisah dengan DB user *least-privilege* tanpa query lintas schema. |
| Cache / Session / Lock | **Redis** | Session/token revocation, caching master data, rate limiting, dan/atau distributed lock (`[TBD / PERLU DISKUSI]`: peran pasti Redis vs DB lock). |
| Object Storage | **RustFS** | Penyimpanan dokumen sensitif (KTP, KK, foto profil, dokumen SP, lampiran izin, slip gaji PDF, dll.). Kompatibilitas S3 API `[TBD / PERLU DISKUSI]`. |
| Database Migration | **Flyway** | Semua perubahan skema wajib melalui file migration berversi; dilarang auto-DDL (`hibernate.ddl-auto=none` atau `validate`). |

### 2.1 Pemanfaatan Fitur Modern Java 25
- Gunakan `record` untuk DTO, request/response payload, value object, dan event contract yang immutable.
- Gunakan `sealed interface` / `sealed class` dengan pattern matching (`switch` expressions exhaustiveness) untuk state machine domain (status approval, tipe pengajuan, hasil kalkulasi payroll, dll.).
- Gunakan **Virtual Threads** untuk workload I/O-bound (query DB, Redis, RustFS) bila kompatibel dengan pool koneksi & library yang dipilih (`[TBD / PERLU DISKUSI]`: konfigurasi sizing pool koneksi DB & pinning check).
- Gunakan `java.time` (`Instant`, `LocalDate`, `LocalDateTime`, `ZonedDateTime`, `ZoneId`) secara ketat; simpan timestamp audit & transaksi dalam UTC (`TIMESTAMPTZ`), dan lakukan konversi zona waktu berdasarkan `timezone` IANA per `company`/lokasi kerja (`P-21`).
- Gunakan `BigDecimal` dengan skala & aturan pembulatan eksplisit untuk semua perhitungan nominal uang/payroll; dilarang memakai `float`/`double`.
- Jaga *null type safety* pada kode Java (gunakan `Objects.requireNonNull(...)`, `Optional.ofNullable(...)`, atau `@NonNull`/`@Nullable` saat memanggil API Spring Data JPA seperti `save`, `findById`, `deleteById`, dan `existsById`).

### 2.2 Konvensi Frontend — Hybrid Thymeleaf Shell & Modular 1-ke-1 *(Disepakati)*
- **Acuan Detail Terpusat**: [`docs/hrms/ui-shell-standards.md`](docs/hrms/ui-shell-standards.md) (shell, header, profil, 8 dashboard role), [`docs/hrms/ui-grid-dialog-standards.md`](docs/hrms/ui-grid-dialog-standards.md) (token skala Light/Dark, grid, Dialog View ↔ Edit), dan [`docs/hrms/menu-matrix.md`](docs/hrms/menu-matrix.md) (18 menu & Dynamic RBAC).
- **Pembagian Render (Hybrid) & Pemisahan 1-ke-1**:
  - **Thymeleaf (server)** hanya merender *shell* awal (`login.html`, `error.html`, `reset-password.html`, `mfa-*.html`, `onboarding.html`, dan kerangka `index.html` + `<meta>` **CSRF token**).
  - **Browser (Vanilla JS ES6+)** merender seluruh konten menu via `fetch()` JSON. Markup per menu di `static/views/menus/<namaMenu>.html` (`<template data-tpl="...">`) dan logika ES Module di `static/js/menus/<namaMenu>.js` (`import`/`export`, `const`/`let`, tanpa `var` atau inline HTML).
  - **Helper Core Wajib Pakai (`static/js/core/`)** — jangan membuat modal/validasi/skeleton manual baru:
    - `ui.js`: `apiFetch` (auto-CSRF + redirect `401` → `/login`), `showToast` (`top-center`), `confirmAction`, `promptReasonDialog` (alasan audit wajib), `setButtonBusy`/`clearButtonBusy`, `validateFormInline`/`setFieldError`, `createSearchableCombobox` (keyboard `ArrowUp`/`Down`/`Enter`/`Esc`), `renderPagination`, dan *Modal Stack*.
    - `crudDialog.js`: `openCrudFlow` (siklus Dialog View ↔ Edit satu *backdrop* persisten, *dirty guard*, drag/resize/maximize desktop, full-screen `< 768px`).
    - `dashboardLoader.js`: *zero-layout-shift skeleton*, `AbortController` saat pindah menu/perusahaan, `IntersectionObserver` widget `LAZY`, dan retry lokal per widget.
    - `template.js` (`renderTemplate`, `renderList`, `renderGridState`, `fillForm`), `format.js` (`applyBadge`, formatter angka/tanggal/masking), dan `theme.js` (`data-bs-theme="light|dark"`).
- **Token Skala Visual, Tema Light/Dark & Anti-Regresi CSS (`app.css`)**:
  - Aset **Bootstrap 5.3+ & Bootstrap Icons** wajib disajikan lokal dari `static/css/vendor/` & `static/js/vendor/` (**dilarang CDN eksternal**).
  - **Hierarki Surface & Ketenangan Visual**: permukaan kartu/tabel/sidebar/modal (`--color-surface`) wajib **1 tingkat lebih terang dari kanvas (`--color-bg`)** baik di Light (`#ffffff` di atas `#f4f6f9`) maupun Dark (`#1c2026` di atas `#14171c`, bukan hitam pekat `#000`). Gunakan warna aksen primer **hanya** untuk aksi primer, menu aktif, tautan utama, dan focus ring; **hindari** *zebra-striping* tabel atau banjir badge berwarna.
  - **Proporsi Kunci**: body/kontrol **`14px` (`0.875rem`, lh `1.5`)**, meta/header tabel `12.5–13px`, judul halaman `20–22px` semibold, angka KPI `24–28px` `tabular-nums`, **dilarang teks `< 12px`**; icon `16–18px`; tinggi kontrol `~37px` desktop (`>= 44×44 px` pada layar `< 768px` / `pointer: coarse` di `hrms` maupun `ess`); radius `8px` kontrol & `12px` card/modal; card padding `16–20px`, gap panel `16px`, gap form `12px`, transisi `150–200ms` (hormati `prefers-reduced-motion`).
  - **Anti-Duplikasi CSS**: perubahan gaya di `app.css` wajib memperbarui token/selektor kanonik yang ada — **dilarang** menumpuk blok override duplikat di akhir file.
- **Keamanan CSP & Aksesibilitas**:
  - Gunakan HTML5 semantik (`aria-*`, `label`, fokus keyboard).
  - **Dilarang** memakai `innerHTML`, `outerHTML`, `insertAdjacentHTML`, atau `document.write` untuk data API/input user (pakai `textContent` / `new Option(...)` / `template.js`).
  - **Patuh CSP Ketat (`script-src 'self'; style-src 'self'`)**: dilarang inline `<script>`, inline event handler (`onclick=...`), atribut HTML `style="..."`, maupun `setAttribute('style', ...)`.
- **Standar Grid, Dialog View & Dialog Edit (`hrms`)**:
  - **App-Shell**: tinggi `100dvh`, `navbar-dark` (judul+versi di kiri desktop, *company switcher* di tengah, identitas **Profil Saya** di **pojok kanan**, tanpa tombol tema/logout/judul menu di header), 3-zona sidebar sticky (`68px` collapsible `>= 1200px`, offcanvas `< 1200px`).
  - **Grid**: tanpa kolom tombol aksi; akses **View/Detail** via `.grid-view-link` pada sel komposit utama (`.cell-composite`), sembunyikan kolom sekunder di mobile dengan `d-none d-md-table-cell`. Status badge/checkbox/integer **rata tengah**; desimal/uang **rata kanan (`tabular-nums`) tanpa simbol mata uang** di dalam sel.
  - **Dialog View ↔ Dialog Edit (`openCrudFlow`)**: dimensi proporsional & identik di kedua mode (`860×740 px` default, `1140×840 px` untuk `size: 'wide'`, `100vw × 100dvh` di `< 768px`) tanpa kedipan *backdrop*.
    - **View**: tombol `Edit` & workflow (`Approve` *success*, `Minta Revisi` [`REQUEST_REVISION` → `NEED_REVISION`] *warning-outline*, `Reject` *danger-outline*) di **bawah tengah** footer; `Minta Revisi`/`Reject`/penonaktifan wajib alasan audit (`promptReasonDialog`). Tanpa tombol Close di bawah kanan.
    - **Edit/Create**: form 2 kolom responsif (`.form-grid`), `Hapus/Nonaktifkan` di kiri bawah (mode Edit + izin), `Batal` & `Simpan` di kanan bawah. Master bervolume besar (`Employee`, `Company`, `Site`, `Unit`, `Position`, `Shift`, `PayGroup`, `PayrollComponent`) wajib memakai ***searchable combobox***.
  - **Filter & Paginasi**: filter default terlipat dengan badge jumlah filter aktif; paginasi `< 768px` ringkas 1 baris (`1–20 · Hal 1`, `rows/page`, `<` / `>`).
- **Standar Interaksi, Keyboard & Verifikasi Visual**:
  - **Konfirmasi & Busy State**: dilarang `window.alert()`/`confirm()`/`prompt()` (tampilkan ringkasan dampak sebelum `Lock/Reopen/Publish Payroll`). Saat mutasi berjalan (`setButtonBusy`): disable tombol + tombol berkonflik, ubah label progres, `aria-busy="true"`, `cursor: wait`; pulihkan tanpa menutup dialog bila gagal (`400`/`409`/`500`).
  - **Validasi Inline & State Layar**: tandai field error inline (`validateFormInline` + pemetaan `field_errors[]`) dan langsung fokus ke field error pertama; tabel/widget wajib memiliki state loading, empty (+ **Reset Filter**), dan error (+ **Coba Lagi**).
  - **Keyboard & Fokus**: `Ctrl+S`/`Cmd+S` memicu **Simpan** pada dialog aktif; `Esc` menutup **hanya layer teratas** (*combobox* → konfirmasi *dirty* → Dialog Edit kembali ke View / Dialog View ke Grid → popover/offcanvas) lalu mengembalikan fokus ke pemicu.
  - **Adaptasi `ess` & UI Adaptif**: `ess` wajib mewarisi token Light/Dark & helper `core/` yang sama dengan komponen mobile-first (*card*/*bottom sheet*/*full-screen dialog*). Sembunyikan picker perusahaan bila `company_count <= 1` dan sembunyikan menu yang nonaktif di `module_toggle`. Setiap perubahan UI signifikan wajib dicek pada **4 kondisi**: *Desktop Light, Desktop Dark, Mobile Portrait (`390×844`), dan alur Dialog View → Edit/Form*.

### 2.3 Konvensi Database, Single Source of Truth & Flyway *(Disepakati)*
- **Lokasi migration terpusat (`shared-db/`)** sebagai *Single Source of Truth* aktual dengan isolasi per schema/DB user:
  - `shared-db/hrms/migrations/` — hanya dijalankan oleh **`hrms`** (DB user `hrms`).
  - `shared-db/ess/migrations/` — hanya dijalankan oleh **`ess`** (DB user `ess`); **hanya** menyimpan state UI/operasional lokal ringan (`ess_notification_read_state`, `ess_user_preference`, `ess_draft_request`, dll.) — **dilarang** menduplikasi master karyawan/cuti/absensi/payroll (`H-04`).
  - *(Fase berikutnya)* `shared-db/openapi/migrations/` bila `openapi` membutuhkan tabel log/outbox/webhook sendiri.
- **Dokumentasi ERD & ringkasan skema**: disimpan di `docs/hrms/database-schema.md` dan `docs/ess/database-schema.md` (peta relasi, RLS, *effective-dating*, indeks utama); file SQL Flyway tetap menjadi acuan final yang harus disinkronkan.
- **Standar Primary Key**: wajib integer — **`BIGINT GENERATED BY DEFAULT AS IDENTITY`** sebagai standar tabel utama/transaksi (atau `SMALLINT`/`INTEGER` untuk tabel referensi kecil). Dilarang memakai `VARCHAR`/`CHAR`/UUID string sebagai PK agar index & `JOIN` tetap efisien. Kode bisnis (`employee_code`, `company_code`, `component_code`, dll.) tetap `VARCHAR` dengan `UNIQUE (tenant_id, ...)`. **Pengecualian non-PK**: `Idempotency-Key` dan object key **RustFS** tetap memakai UUID acak.
- **Dokumentasi skema wajib**: setiap tabel baru wajib disertai `COMMENT ON TABLE ...`, dan kolom-kolom penting wajib disertai `COMMENT ON COLUMN ...`.
- **Kontrak API (`contracts/`)**: modul Gradle `contracts/` menjadi *single source of truth* untuk DTO/event `record` berversi (`hrms ↔ ess`), dan `contracts/openapi.yaml` disiapkan untuk fase `openapi`.
- Penamaan migration: sequential `V1__...`, `V2__...` (atau `V<YYYYMMDDHHMM>__<deskripsi_singkat>.sql` bila tim menghendaki timestamp). Migration yang sudah dijalankan di lingkungan bersama **immutable** (tidak boleh diedit; perubahan baru wajib file baru).
- Wajib ada constraint unik/idempotency key, index query utama, dan tabel audit. Strategi backup, retention, dan partisi tabel besar (absensi, audit log) `[TBD / PERLU DISKUSI]`.

### 2.4 Konvensi Layering Backend (`Controller → Service → Repository`) *(Disepakati)*
- **`Controller`**: hanya menangani HTTP request/response, `@Valid` DTO/`record`, otorisasi awal (`@PreAuthorize`), serta konteks sesi/`correlation_id`. **Dilarang** memanggil `Repository`, `EntityManager`, `JdbcTemplate`, atau menulis query/logika bisnis langsung di `Controller` (termasuk untuk endpoint baca sederhana — tetap lewat `Service` tipis).
- **`Service`**: pusat seluruh logika bisnis, batas `@Transactional`, validasi domain (overlap, *lock period*, *data scoping* & RLS `app.tenant_id`), `Idempotency-Key`, masking/enkripsi PII, `AuditLogService`, dan orkestrasi RustFS / `notification_outbox`.
- **`Repository`**: satu-satunya lapisan akses PostgreSQL (Spring Data JPA / `JdbcTemplate` *parameterized query*); **dilarang** memuat logika HTTP/bisnis.
- **Design Pattern & Standar Coding Efisien**:
  - **Package-by-Feature**: kelompokkan kode per modul (mis. `hris.hrms.employee.{controller,service,repository,dto,domain}`).
  - **Strategy Pattern**: untuk aturan yang sering berubah/berbeda antar klien (`Pph21TaxCalculator` `P-22`, prorata `P-14`, validator absensi `Geofence`/`QR`/`Free`).
  - **State Machine Eksplisit**: `sealed interface` + `switch` exhaustive untuk transisi `leave_request`, `payroll_period`, dan `payroll_run`.
  - **Value Object (`record`)**: mis. `DateRange`, `Money` (`BigDecimal` + `HALF_UP`), dan typed **`@ConfigurationProperties` (`record` + `@Validated`)** untuk *fail-fast* config runtime.
  - **Port / Adapter Tipis**: bungkus I/O eksternal (`DocumentStoragePort` RustFS, `MalwareScannerPort` ClamAV/no-op, `EmailSenderPort` SMTP/SES) agar mudah di-unit-test.
  - **ArchUnit Guard** *(direkomendasikan)*: test otomatis untuk mencegah `Controller` memanggil `Repository` langsung, `ess` bergantung ke `hrms`, atau `hrms`/`ess` bergantung ke `openapi`.
  - **Inject `java.time.Clock`**: hindari `Instant.now()`/`LocalDate.now()` langsung di `Service` agar uji shift lintas hari, `BACKDATE`, SLA `OVERDUE`, SP `EXPIRED`, dan batas 90 hari pasca exit deterministik.
  - **Query & Pool Hygiene**: wajib `spring.jpa.open-in-view=false` dan dilarang `findAll()` tanpa paginasi pada tabel bervolume besar (`employee`, `attendance_log`, `payroll_line`, `audit_log`).
  - **Testcontainers PostgreSQL 18**: integration test skema/RLS/trigger wajib berjalan di PostgreSQL asli (dilarang menggantinya dengan H2).
  - **Kontrak Error Seragam**: gunakan satu `ApiErrorResponse` di `contracts/` (`code`, `message`, `correlation_id`, `field_errors[]`) lintas `hrms`/`ess`/`openapi`.

### 2.5 Standar Dokumentasi & Komentar Kode *(Disepakati)*
- **Format standar**:
  - **Backend (Java 25)**: gunakan **Javadoc (`/** ... */`)** pada setiap `class`, `record`, `interface`, `enum`, dan *method* publik/domain penting (sertakan `@param`, `@return`, `@throws` untuk API/service non-trivial).
  - **Frontend (Vanilla JS ES6+)**: gunakan **JSDoc (`/** ... */`)** pada fungsi ekspor (`export function`), helper di `static/js/core/`, serta *handler* alur penting di `static/js/menus/*.js`.
- **Prinsip utama (*Explain WHY, not WHAT*)**: jelaskan **alasan bisnis, dasar aturan/regulasi, *edge case*, dan efek samping** — jangan menulis komentar redundan yang hanya mengulang nama kode.
- **Area HRIS yang wajib diberi komentar inline pada baris kode penting**:
  1. **Pajak PPh 21**: referensi aturan (mis. TER bulanan PP 58/2023, Pasal 17 Desember/akhir), agregasi bruto/bonus/THR, `GROSS`/`NETT`/`GROSS_UP`/`MIX`, PTKP, dan pembulatan.
  2. **Gaji, Prorata & BPJS**: rumus prorata (termasuk *mid-month split*), urutan prioritas potongan & proteksi THP non-negatif (`CARRY_FORWARD`), *cap* upah BPJS, dan fallback `tax_office_id`.
  3. **Lembur & Timesheet / Absensi**: rumus lembur, shift lintas hari (`is_cross_day` & `BY_SHIFT_WORK_DATE`), `grace_mode` (`FULL`/`EXCESS_ONLY`), aturan istirahat (`DEDUCT_EXCESS`/`DEDUCT_ACTUAL`/`MISSING_BREAK_IN`), `MISSING_OUT`, *cooldown*, dan validasi `allowed_site`.
  4. **Cuti, Approval & SLA**: potong/refund saldo, `ADVANCE_LEAVE`, matriks kompatibilitas (`P-04`), `NEED_REVISION`, `BACKDATE`, eskalasi `OVERDUE`, dan delegasi non-transitif.
  5. **Keamanan, RLS & Konkurensi**: `SET LOCAL app.tenant_id`, pola `SECURITY DEFINER` + `app.lookup_token_hash` (`V7`), `pg_advisory_xact_lock`, row lock `FOR UPDATE`/`FOR SHARE` (`C-04`), enkripsi/`blind_index`, guardrail anti-lockout `roleAccess`, dan mitigasi XSS/CSRF/IDOR.
  6. **State Machine & Efek Samping**: syarat transisi status (`payroll_period`, `payroll_run`, `leave_request`), `HARD_BLOCK` exit clearance + *override* `SYSTEM_ADMIN`, dan *instant revocation* session Redis.
- **Bahasa**: Bahasa Indonesia ringkas & konsisten (istilah teknis, kode enum, dan nama variabel tetap apa adanya). Dilarang menulis secret/password/data PII asli di dalam komentar.

---

## 3. Standar Keamanan Siber

### 3.1 Autentikasi & Otorisasi (Auth / RBAC)
- **Standar autentikasi (Disepakati — `P-02`)**: **stateful session di Redis** dengan cookie `HttpOnly` + `Secure` + `SameSite=Lax/Strict` (memungkinkan *instant revocation* saat terminasi/insiden & mengurangi risiko pencurian token via XSS), namespace session & idle timeout terpisah untuk `hrms` (lebih ketat) dan `ess`, serta **MFA wajib** untuk role berprivilese tinggi (`HR Admin`, `Payroll Officer`, `System Admin`).
- **Komunikasi internal `ess` → `hrms` & *instant revocation* lintas namespace (`C-01`)**: panggilan internal `ess → hrms` wajib terautentikasi via **mTLS** atau **signed short-lived internal JWT (30–60 detik)** yang memuat `sub`, `tenant_id`, `session_id`, `roles`, dan `X-Correlation-Id` (dilarang mempercayai header identitas polos). Simpan index sekunder `user_sessions:{tenantId}:{userId}` di Redis agar terminasi mendadak di `hrms` langsung mencabut seluruh session aktif user di namespace `hrms` maupun `ess`.
- **Defense-in-Depth Multi-Tenant & Scoping (`C-02`, `F-CRIT-01`, `F-HIGH-05`)**: selain filter aplikasi, terapkan **PostgreSQL Row-Level Security (RLS)** dengan ekspresi aman **`NULLIF(current_setting('app.tenant_id', true), '')::bigint`** per transaksi (khususnya melindungi PK sequential `BIGINT` dari kebocoran lintas `tenant`). Untuk *pre-login* `user_account`, wajibkan input `tenant_code`/subdomain (atau fungsi `SECURITY DEFINER` terbatas); bila fungsi dimiliki role non-superuser `NOBYPASSRLS` pada tabel **`FORCE ROW LEVEL SECURITY`** (seperti `password_reset_token`/`user_invitation`), gunakan policy `SELECT` terbatas berbasis **`NULLIF(current_setting('app.lookup_token_hash', true), '')`** yang di-set dan langsung dikosongkan di dalam fungsi (`V7`). Untuk *scheduled job* ShedLock multi-tenant, iterasi per `tenant_id` aktif dengan `SET LOCAL app.tenant_id`. Pada setiap panggilan internal `ess → hrms`, `hrms` wajib memvalidasi kepemilikan & status `employment_id` (blokir `RESIGNED`/`TERMINATED` kecuali `GET /payslips` selama masa *read-only* `P-12`). Pisahkan secara tegas scope RBAC **`employer_company_id`** (HR/Payroll/SP) vs **`work_company_id`** (operasional/`CLIENT_SUPERVISOR` pada *outsourcing*, tanpa akses gaji/SP/dokumen pribadi). Rekening bank payroll melekat pada `employment` (bukan tunggal di `person`).
- Terapkan **RBAC** berbasis least privilege dan **data scoping** di sisi server (karyawan hanya dapat mengakses data miliknya; atasan hanya bawahan sesuai struktur organisasi/delegasi aktif; HR/Payroll sesuai cakupan peran & unit/entitas).
- Semua endpoint selain allowlist publik eksplisit wajib terautentikasi (**deny by default**).
- Validasi otorisasi wajib dilakukan di backend untuk setiap request (mencegah IDOR/BOLA); jangan pernah mempercayai `employeeId`/`companyId` dari client tanpa verifikasi terhadap konteks sesi.
- Kredensial password wajib di-hash dengan algoritma adaptif modern (**Argon2id** sebagai rekomendasi utama; BCrypt cost tinggi jika diwajibkan standar library).
- Terapkan rate limiting & temporary lockout pada endpoint login berbasis Redis untuk mitigasi brute force/credential stuffing.

### 3.2 Validasi Input & Kontrak API
- Validasi ketat di batas API (server-side) menggunakan Bean Validation (`@Valid`) dan aturan bisnis eksplisit (tipe, panjang, format, rentang tanggal, enum valid).
- **Anti Mass Assignment**: wajib gunakan DTO/`record` eksplisit untuk request body; dilarang *bind* entity JPA langsung ke controller.
- Tolak field tak dikenal bila sesuai kebijakan keamanan payload.
- Terapkan batas ukuran request body dan batas upload file sesuai kebijakan **`P-19`** (default configurable: foto profil 2 MB, dokumen 5 MB, import payroll 10 MB; validasi ekstensi & magic bytes/MIME aktual).
- Untuk `openapi` (`P-18`): wajib **`OAuth2 Client Credentials`** (JWT 5–15 mnt, scope ketat per endpoint) + **IP Allowlist *configurable*** (opsi **mTLS** bila IP dinamis), validasi wajib parameter `company_code` terhadap scope `tenant_id`/`allowed_company_ids` client, **webhook signing `HMAC-SHA256`** (`X-Timestamp` ±5 mnt + *constant-time verify* `MessageDigest.isEqual`), serta **rate limiting berbasis Redis** (*configurable* per `client_id`/endpoint, respons `429` + `Retry-After`).

### 3.3 Proteksi Injeksi, XSS, & CSRF
- **SQL Injection**: wajib parameterized query / prepared statement / ORM binding; dilarang konkatenasi string SQL dari input pengguna. Dynamic `ORDER BY` / filter nama kolom pada grid wajib memakai **whitelist eksplisit**.
- **XSS**: output encoding di server & client; di Vanilla JS gunakan `textContent`/escaping; terapkan header `Content-Security-Policy (CSP)`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, dan `Strict-Transport-Security (HSTS)` di environment HTTPS.
- **CSRF**: wajib aktif untuk autentikasi berbasis cookie (synchronizer token / double-submit + atribut `SameSite`); verifikasi header `Origin`/`Referer` pada endpoint mutasi.
- **Error Handling**: jangan mengekspos stack trace, detail SQL, path internal, atau informasi sensitif pada response API/UI. Gunakan kode error terstruktur dan correlation ID.

### 3.4 Isolasi Akses File & Dokumen Sensitif (RustFS)
- Semua dokumen sensitif (KTP, KK, NPWP, kontrak, SP, foto profil, lampiran medis/izin, slip gaji) disimpan di **bucket privat** RustFS (tidak pernah public read).
- Gunakan **object key acak/non-guessable** (mis. UUID + prefix kategori/tenant), **jangan** gunakan NIK, nama file asli, atau path yang memuat PII langsung.
- Akses download/preview wajib melalui otorisasi backend: **streaming proxy terotorisasi** sebagai default (disepakati — `P-19`), atau pre-signed URL berumur pendek (**TTL 60–120 detik** bila diperlukan). Respons proxy wajib menyertakan header anti-XSS/MIME-sniffing: `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`, dan `Content-Disposition: attachment` untuk file non-preview aman (`H-07`).
- Batas ukuran & validasi upload default (*configurable*): foto profil **maks 2 MB** (`jpg/jpeg/png/webp`), dokumen **maks 5 MB** (`pdf/jpg/jpeg/png`), batch import payroll **maks 10 MB** (`csv/xlsx`), dengan verifikasi **magic bytes/MIME aktual**.
- Malware scan (mis. **ClamAV**) disarankan berjalan asinkron via status **`PENDING_SCAN → CLEAN / INFECTED`** (download diblokir sampai `CLEAN`) & enkripsi level kolom PII (`NIK`, `NPWP`, `nomor rekening` — **AES-256-GCM + `key_version` + *blind index* HMAC ber-`tenant_id`**) bersifat **configurable saat runtime** (bukan saat build) sesuai kebijakan klien. Lihat panduan operasional di [`docs/enkripsi-data.md`](docs/enkripsi-data.md).

### 3.5 Audit Trail & Logging
- Catat setiap aksi sensitif dan perubahan data kritikal: autentikasi/gagal login, perubahan RBAC, mutasi data karyawan, SP, mutasi jabatan, approval/delegasi, akses/download dokumen sensitif, ***unmask* PII (`NIK`/`NPWP`/rekening/gaji)**, ***bulk export* CSV/Excel** (`H-07`), perubahan master kebijakan, dan seluruh siklus payroll (draft, lock, posting, reopen).
- Minimum atribut audit log: `event_id`, `tenant_id`, `company_id`, `timestamp` (UTC), `actor_id`, `actor_role`, `impersonator_or_delegate_id` (bila ada), `action`, `entity_type`, `entity_id`, `before_snapshot`/`diff` (dengan masking PII sensitif), `reason`, `ip_address`, `user_agent`, `correlation_id`.
- Audit log bersifat **append-only** — wajib ditegakkan di level database (role aplikasi hanya memiliki privilege `INSERT`/`SELECT` + trigger PostgreSQL penolak `UPDATE`/`DELETE`).
- Dilarang mencatat password, token, secret, API key, isi dokumen, atau data PII penuh (KTP/rekening) ke application log.

### 3.6 Manajemen Secret
- Dilarang menyimpan kredensial DB, Redis, RustFS, signing key, atau API key di source code, file konfigurasi yang di-commit, atau image container.
- Pastikan `.gitignore` selalu diperbarui agar file sensitif (`.env`, `*.key`, `*.pem`, `*.p12`, `*.jks`, `application-secret.*`, dll.) tidak pernah masuk ke repository.
- Gunakan environment variable atau secret manager terpusat (`[TBD / PERLU DISKUSI]`: Vault, KMS cloud, Docker/K8s Secrets, dll.).
- Rotasi berkala untuk secret/key dan pemisahan penuh secret antar environment (`dev`, `staging`, `prod`).

---

## 4. Transaksi, Idempotency, & Lock Period

### 4.1 Idempotency
- Semua operasi mutasi yang berisiko duplicate submit/retry (clock-in/out, pengajuan cuti/izin, approval, generate/post payroll, endpoint & webhook `openapi`) wajib mendukung **idempotency**.
- Pola wajib: header `Idempotency-Key` (atau business uniqueness key) yang disimpan bersama hash payload & status/response di database (dengan unique constraint) dan/atau Redis sebagai fast-path.
- Konflik kunci yang sama dengan payload berbeda harus ditolak (`409 Conflict` / `422 Unprocessable Entity`).
- TTL penyimpanan default `Idempotency-Key` (`F-HIGH-06`): **24 jam** untuk absensi/pengajuan/approval, **7 hari** untuk mutasi master/organisasi, dan **90 hari** (atau permanen per batch) untuk operasi payroll & webhook `openapi`.

### 4.2 Transaksi & Konsistensi Data
- Batas transaksi (`@Transactional`) dijaga sependek mungkin; **jangan** memanggil I/O eksternal (RustFS upload, email/push notification, HTTP call) di dalam transaksi database aktif.
- Gunakan optimistic locking (`@Version`) untuk entitas yang dapat diubah bersamaan (saldo cuti, pengajuan, konfigurasi master).
- Gunakan pessimistic lock atau unique constraint + transactional state transition untuk operasi kritikal (approval ganda, pemotongan saldo cuti, eksekusi payroll).

### 4.3 Mekanisme Lock Period (Teknis)
- Status periode (mis. absensi/payroll) wajib divalidasi di **backend service layer** dan diperkuat dengan guard/constraint pada operasi batch.
- Setelah periode berstatus `LOCKED` atau `CLOSED`, seluruh mutasi yang memengaruhi tanggal dalam periode tersebut (koreksi absensi, approval retroaktif, perubahan komponen payroll, mutasi efektif mundur) wajib ditolak secara deterministik kecuali melalui alur reopen resmi berotorisasi dan tercatat di audit log (detail bisnis di [`docs/business-rules.md`](docs/business-rules.md)).
- Untuk menghindari race condition saat proses lock/generate payroll berjalan (`C-04`), pisahkan entitas **`payroll_period`** dan **`payroll_run`**, gunakan lock terkoordinasi (**PostgreSQL row lock** `SELECT ... FOR SHARE` pada mutasi harian vs `SELECT ... FOR UPDATE` saat `LOCK`, atau advisory lock shared/exclusive per `(company_id, period_id)`), dan simpan ***immutable calculation snapshot*** (gaji, PTKP, tarif pajak/BPJS, hari kerja, komponen) saat `CALCULATED`/`LOCKED` agar perubahan master data tidak mengubah histori payroll.
- **Isolasi Kalkulasi Pajak (`C-05`)**: karena regulasi pajak dapat berubah tiap tahun, seluruh logika perhitungan PPh 21 (TER Jan–Nov, rekalkulasi Pasal 17 Desember/masa terakhir, metode `GROSS`/`NETT`/`GROSS_UP`/`MIX`, dan kategori pegawai khusus) **wajib diisolasi dalam class/komponen tersendiri** (mis. `hris.hrms.payroll.tax` — `Pph21TaxCalculator` / *strategy* per kategori pegawai) dengan **parameter tarif ber-`effective_date` di database** (dilarang *hardcode* angka tarif di Java), sehingga mudah dimodifikasi dan diuji via unit test terpisah.

### 4.4 Kesiapan Horizontal Scaling
- **Stateless Application Tier**: dilarang menyimpan session, cache penting, file upload, atau antrean kerja hanya di memori instance (*in-memory*) maupun disk lokal agar aman berjalan multi-instance di balik load balancer.
- **Session & Dokumen Terpusat**: session `hrms`/`ess` terpusat di **Redis** (`P-02`); seluruh dokumen sensitif (KTP, KK, SP, lampiran, slip gaji PDF) disimpan di **RustFS** (`P-19`).
- **Concurrency Terpusat**: dilarang mengandalkan `synchronized` / *in-memory lock* untuk konsistensi lintas request; gunakan constraint DB, `Idempotency-Key`, `@Version`, serta PostgreSQL advisory lock / Redis distributed lock.
- **Scheduled Job Terdistribusi**: semua job terjadwal (reminder/eskalasi SLA `P-06`, kedaluwarsa SP `P-10`, pencabutan akses pasca exit `P-12`, jadwal publish slip gaji `P-16`, dan migrasi *re-encrypt* `P-19`) wajib dilindungi ***distributed lock*** (mis. **ShedLock** berbasis PostgreSQL/Redis) agar tidak berjalan ganda di multi-instance.

### 4.5 Kebijakan Notifikasi Email (Teknis) *(Disepakati)*
- **Pengiriman asinkron via `notification_outbox`**: dilarang memanggil SMTP/provider email di dalam `@Transactional` DB. Event disimpan ke tabel outbox dalam transaksi bisnis, lalu diproses worker asinkron ber-***distributed lock*** dengan **idempotency** dan retry *exponential backoff* (`PENDING` → `SENT` / `FAILED`).
- **Kredensial & *sender* runtime**: kredensial SMTP/provider API wajib dari **env runtime / Secret Manager** (bukan di Git/build). Nama pengirim & `reply-to` dapat dikonfigurasi per `tenant`/`company`.
- **Keamanan isi email & token**: **dilarang** mencantumkan nominal gaji, NIK, NPWP, rekening, isi SP, KTP/KK, atau detail medis di subject/isi email — gunakan ringkasan netral + *deep link* terautentikasi. Lampiran PDF slip gaji khusus eks-karyawan mode email (`P-12`) wajib **terproteksi password**. Link aktivasi/reset password wajib sekali pakai, TTL pendek (**15–30 menit**), dan hanya hash token yang disimpan.

---

## 5. Observability, Testing Teknis, & Deployment

- **Observability & Error Logging**:
  - **Pisahkan log**: `audit_log` (bisnis/keamanan, *append-only* di PostgreSQL) ≠ *application/error log* (**structured JSON ke `stdout`/`stderr`**, bukan file di disk lokal instance, untuk dikumpulkan *log collector* seperti Loki/ELK/OpenSearch — stack collector `[TBD / PERLU DISKUSI]`).
  - **Error operasional UI**: gunakan tabel/status terstruktur untuk kegagalan yang perlu ditindaklanjuti admin/HR (mis. `FAILED` di `notification_outbox` atau detail baris gagal *import payroll*), bukan menulis seluruh error `500` ke DB.
  - **`correlation_id` end-to-end**: setiap request diberi `correlation_id` di MDC log dan diteruskan `ess` → `hrms` lewat header `X-Correlation-Id`. Pada error `5xx`, UI hanya menampilkan pesan ramah + `correlation_id` (tanpa stack trace/SQL mentah).
  - **Level log & anti-bocor PII**: gunakan `ERROR` (`5xx`, gagal DB/Redis/RustFS/SMTP/job), `WARN` (gagal login berulang, `403`, konflik `Idempotency-Key`, *rate limit*), `INFO` (lifecycle, durasi batch). Dilarang mencatat password, session/cookie, token, secret, `NIK`/`NPWP`/rekening penuh, isi dokumen, atau nominal gaji (wajib *masking helper*).
  - **Health & alerting**: sediakan `/health/live` dan `/health/ready` (tanpa info sensitif), metrik dasar HTTP/DB/Redis/RustFS, serta alerting tim teknis untuk lonjakan `5xx`, gagal job payroll/outbox, atau health check gagal `[TBD / PERLU DISKUSI]`.
- **Testing Teknis**: unit test untuk domain logic (terutama perhitungan payroll, shift lintas hari, overlap, state machine), integration test dengan PostgreSQL/Redis/RustFS (mis. Testcontainers `[TBD / PERLU DISKUSI]`), dan verifikasi migration Flyway dari skema kosong.
- **Konfigurasi Build & CI/CD**: monorepo multi-module Gradle Groovy DSL (`contracts/`, `hrms/`, `ess/`, nanti `openapi/`); detail containerization dan pipeline CI/CD `[TBD / PERLU DISKUSI]`.

---

## 6. Bagian Terbuka / Placeholder Diskusi Teknis

> Daftar lengkap item yang masih ditunda dicatat di [`docs/pending-decisions.md`](docs/pending-decisions.md).
> Topologi DB `hrms`–`ess` (`P-01`) dan model auth/sesi (`P-02`) sudah **disepakati**.

1. Strategi repository & build sudah **disepakati**: **monorepo multi-module dengan Gradle** (`contracts/`, `hrms/`, `ess/`, nanti `openapi/`).
2. Arsitektur frontend sudah **disepakati**: **Hybrid Thymeleaf Shell + Modular 1-ke-1 Vanilla HTML (`<template data-tpl="...">`) / Vanilla CSS / Vanilla JS (ES6+)** dengan `fetch()` JSON.
3. Strategi multi-zona waktu & prioritas 4 skenario (`P-21`) sudah **disepakati**: simpan timestamp dalam UTC (`TIMESTAMPTZ`) + kolom `timezone` IANA per `company`/lokasi kerja; fokus UI/QA v1 dimulai dari **1 Perusahaan** (+ uji dasar *Payroll Only* standalone) dengan fondasi `tenant` → `company` + `person`/`employment`/`assignment` + *module toggle*. Konsolidasi pajak/BPJS untuk >1 `employment` lintas `company` dibahas pada fase lanjut bila diperlukan.
4. Integrasi `openapi` (`P-18`) sudah **disepakati**: REST internal `openapi → hrms` (mTLS/signed JWT seperti `ess` `C-01`), *transactional outbox* PostgreSQL + ShedLock (*exponential backoff* → `DEAD_LETTER` + alert + *manual replay*), tanpa wajib Kafka/RabbitMQ di v1. Spesifikasi API tersedia di `contracts/openapi.yaml`.
5. Keamanan dokumen RustFS & enkripsi kolom (`P-19`) sudah **disepakati** — detail teknis & SOP rotasi/backup kunci ada di [`docs/enkripsi-data.md`](docs/enkripsi-data.md).
