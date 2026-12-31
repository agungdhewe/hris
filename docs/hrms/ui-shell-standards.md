# Standar Shell UI, Header, Company Switcher & Halaman Profil — HRMS

> Dokumen ini menjadi acuan tunggal untuk struktur template halaman (*shell*), tata letak header desktop/mobile, *company switcher*, orientasi mobile, dan halaman **Profil Saya** pada aplikasi `hrms`.
> Gunakan dokumen ini saat *debugging*, mengubah tampilan shell, atau menambah menu baru.

---

## 1. Sumber Konfigurasi dari `.env`

| Env Variable | Property Spring | Default | Fungsi di UI |
| :--- | :--- | :--- | :--- |
| `APP_TITLE` | `app.info.title` | `HRIS Back-Office` | Judul aplikasi di header desktop (disembunyikan di mobile). |
| `APP_VERSION` | `app.info.version` | `0.1.0` | Badge versi di sebelah kanan judul aplikasi (disembunyikan di mobile). |

> [!NOTE]
> `APP_TITLE` dan `APP_VERSION` bukan secret. Nilainya dikirim ke frontend melalui `GET /api/v1/ui/context` (dan dapat juga dirender awal pada shell Thymeleaf `index.html`).

---

## 2. Tata Letak Header, Sidebar & App-Shell

- **Stack & Aset Lokal**: **Bootstrap 5.3+ & Bootstrap Icons** disimpan lokal di `static/css/vendor/` dan `static/js/vendor/` (**tanpa CDN eksternal** karena CSP `'self'`), dengan override minimal di `app.css`.
- **Full-Viewport App-Shell**: menggunakan tinggi **`100dvh`**, **`navbar-dark`**, **mini-sidebar collapsible (`68px` pada `>= 1200px`)**, dan **offcanvas sidebar (`< 1200px`)**.
- **Tema Light & Dark Mode**: menggunakan atribut **`<html data-bs-theme="light|dark">`** (tersimpan di `localStorage` dengan fallback `prefers-color-scheme`) dan CSS variables Bootstrap (`--bs-body-bg`, `--bs-tertiary-bg`, `--bs-body-color`, `--bs-secondary-color`, `--bs-border-color`, `--bs-primary-rgb`).
- **Grid & Dialog Terpusat**: gunakan sel komposit vertikal + `d-none d-md-table-cell` untuk kolom non-esensial di mobile, serta helper Dialog View ↔ Dialog Edit terpusat **`crudDialog.js`** sesuai [`ui-grid-dialog-standards.md`](ui-grid-dialog-standards.md).

### Desktop (`>= 768px`)

```text
+---------------------------------------------------------------------------------+
| [◧] [Judul Aplikasi] [v0.1.0]        [Nama Perusahaan v]     [Nama User Avatar] |
+--------------------+------------------------------------------------------------+
| [Cari menu...    ] | <main>                                                     |
| [Dashboard       ] | Default: Dashboard sesuai role aktif                       |
| ------------------ | Saat pilih menu lain: Judul Menu (BUKAN di header)         |
| Sidebar Menu       | Konten grid / filter / form / profil                       |
| (scrollable)       |                                                            |
| ...                |                                                            |
| ------------------ |                                                            |
| [Keluar / Logout]  |                                                            |
+--------------------+------------------------------------------------------------+
```

### Mobile Portrait (`< 768px`)

```text
+----------------------------------------+
| [≡] [Nama Perusahaan v]       [Avatar] |
+----------------------------------------+
| <main>                                 |
| Judul Menu + konten mobile-friendly    |
+----------------------------------------+
```

### Mobile Landscape (`orientation: landscape` pada layar kecil)

- Wajib menampilkan ***overlay* peringatan** penuh yang meminta pengguna memutar perangkat kembali ke posisi **portrait**.
- Diterapkan menggunakan CSS media query (mis. `@media (orientation: landscape) and (max-height: 540px)` / `(max-width: 960px) and (pointer: coarse)`) agar bekerja konsisten sejak render pertama tanpa bergantung pada JS.

### Aturan Komponen Shell (Wajib)

1. **Tanpa judul menu di header** — judul halaman/menu hanya tampil di dalam area `<main>`.
2. **Tanpa tombol Logout di header** — dipindahkan ke **kiri bawah sidebar** (footer tetap/sticky di `<aside id="app-sidebar">`) dan tersedia juga di halaman **Profil Saya**.
3. **Tanpa tombol switch Dark/Light di header** — dipindahkan ke halaman **Profil Saya**.
4. **Identitas User (Pojok Kanan)**:
   - Desktop: nama user yang login + avatar/icon user di pojok kanan header.
   - Mobile: cukup avatar/icon user saja di pojok kanan header (target sentuh `>= 44×44 px`).
   - Dapat diklik → membuka halaman **Profil Saya** (`profile.html` + `profile.js`).
5. **Judul Aplikasi & Versi**:
   - Di area kiri header (di sebelah kanan tombol collapse sidebar pada `>= 1200px` atau hamburger pada `< 1200px`), berisi `APP_TITLE` + badge `APP_VERSION`.
   - **Disembunyikan di mobile** (`< 768px`).
6. **Nama Perusahaan (Tengah Desktop → Kiri Mobile)**:
   - Menampilkan nama perusahaan yang sedang aktif.
   - Jika user memiliki akses ke **`> 1` perusahaan**, area ini dapat diklik dan memunculkan ***searchable combobox*** untuk memilih perusahaan aktif.
   - Saat perusahaan aktif berubah:
     - Simpan `activeCompanyId` di state shell (`app.js`).
     - Teruskan `activeCompanyId` ke konteks menu (`uiContext.activeCompanyId`) dan panggil ulang/refresh menu yang sedang terbuka.
     - Semua request menu yang membutuhkan filter perusahaan wajib mengirim `companyId` tersebut, dan **backend wajib memvalidasi** `companyId` terhadap daftar perusahaan yang diizinkan untuk sesi user (anti-IDOR).

## 2.1 Struktur 3 Zona Sidebar Sticky (`#app-sidebar`)

`<aside id="app-sidebar">` disusun sebagai *flex column* dengan 3 zona:
1. **Sticky Atas (`flex-shrink: 0`)**:
   - **Search Menu** (`type="search"`, live filter *case-insensitive* terhadap label menu; tekan `Esc` untuk reset; sembunyikan heading grup yang kosong).
   - **Dashboard** tepat di bawah search input (selalu tampil, tidak ikut tersembunyi oleh filter pencarian).
2. **Scrollable Tengah (`flex: 1; overflow-y: auto`)**: daftar grup menu yang tersaring `module_toggle` (dan diselaraskan dengan [`menu-matrix.md`](menu-matrix.md)).
3. **Sticky Bawah (`flex-shrink: 0`)**: tombol **Logout (`Keluar`)**.

## 2.2 Dashboard Khusus per Role (Modular 1-ke-1)

Setiap role memiliki file dashboard terpisah agar tampilan, KPI, dan alur kerja masing-masing role fokus dan mudah diubah tanpa saling memengaruhi:

| `role_code` (Urutan Prioritas) | Template HTML (`static/views/menus/`) | Modul JS (`static/js/menus/`) | Fokus Utama |
| :--- | :--- | :--- | :--- |
| `SYSTEM_ADMIN` | `dashboardSystemAdmin.html` | `dashboardSystemAdmin.js` | Kesehatan sistem, ringkasan lintas modul/perusahaan, undangan pending, status `module_toggle`, peringatan override. |
| `HR_ADMIN` | `dashboardHrAdmin.html` | `dashboardHrAdmin.js` | Headcount & status karyawan, cuti `PENDING`/`OVERDUE`, onboarding & exit clearance aktif, SP aktif. |
| `PAYROLL_OFFICER` | `dashboardPayrollOfficer.html` | `dashboardPayrollOfficer.js` | Status periode & run payroll (`DRAFT`/`CALCULATED`/`LOCKED`/`PUBLISHED`), jumlah karyawan `pay_group`, kesiapan hitung. |
| `AUDITOR` | `dashboardAuditor.html` | `dashboardAuditor.js` | Aktivitas `audit_log` 7 hari terakhir, event sensitif (`UNMASK`/`EXPORT`/`OVERRIDE`), ringkasan read-only. |
| `MANAGER` | `dashboardManager.html` | `dashboardManager.js` | Anggota tim/unit, cuti menunggu *approval*, tugas onboarding & *sign-off* exit clearance unit. |
| `UNIT_PIC` | `dashboardUnitPic.html` | `dashboardUnitPic.js` | Daftar tugas onboarding & item exit clearance unit yang masih `PENDING`. |
| `CLIENT_SUPERVISOR` | `dashboardClientSupervisor.html` | `dashboardClientSupervisor.js` | Karyawan penempatan di `WORK_COMPANY`, jadwal shift aktif, item exit clearance klien (**tanpa PII sensitif/gaji/SP**). |
| `EMPLOYEE` | `dashboardEmployee.html` | `dashboardEmployee.js` | Sisa saldo cuti, status pengajuan terbaru, jadwal shift hari ini/berikutnya, status absensi hari ini. |

- Menu **Dashboard** menjadi **halaman default** saat `/` dimuat; `app.js` memuat file dashboard sesuai role utama (berdasarkan urutan prioritas di atas bila user memiliki lebih dari 1 role).
- Di backend, gunakan **Strategy Pattern** per widget (`DashboardWidgetProvider`) dengan manifest ringan agar tiap komponen dashboard dapat di-*lazy load* secara independen tanpa *lag*:
  - `GET /api/v1/dashboard?companyId={activeCompanyId}` → hanya mengembalikan **manifest ringan** (role aktif, `activeCompanyId`, dan daftar `widgetKey` yang diizinkan untuk role + `module_toggle`).
  - `GET /api/v1/dashboard/widgets/{widgetKey}?companyId={activeCompanyId}` → memuat data **1 widget saja** (divalidasi terhadap whitelist `widgetKey` milik role & `allowedCompanies`, anti-IDOR/BOLA).
- Di frontend, render **skeleton placeholder** secara instan (hormati `prefers-reduced-motion` & Dark/Light mode), muat widget utama paralel dengan **`AbortController`** (dibatalkan saat ganti perusahaan/menu), dan gunakan **`IntersectionObserver`** untuk widget di bawah lipatan (*below the fold*). Kegagalan 1 widget tidak boleh menjatuhkan seluruh dashboard (tampilkan *empty/error state* lokal + tombol **"Coba Lagi"**).
- Otomatis *refresh* saat perusahaan aktif berubah lewat *company switcher*.
- Backend wajib memvalidasi `companyId` (anti-IDOR), menghormati `module_toggle` (mis. mode *Payroll Only*), menerapkan RLS `app.tenant_id`, dan **dilarang** membocorkan data PII/gaji ke role non-berwenang seperti `CLIENT_SUPERVISOR`.

## 2.3 Standar Login & Reset Password

- **Remember Me**: hanya menyimpan `tenant_code` dan `username` di `localStorage` saat dicentang (**dilarang** menyimpan password plaintext). Gunakan `autocomplete="username"` dan `autocomplete="current-password"` agar browser password manager menangani *autofill* secara aman.
- **Reset / Forgot Password**: wajib memiliki field **`confirmPassword`** dengan validasi kecocokan di frontend (inline error) dan backend (`400 BAD_REQUEST`).

---

## 3. Halaman Profil Saya (`profile`)

Mengikuti pola **Hybrid 1-ke-1**:
- Markup template: `hrms/src/main/resources/static/views/menus/profile.html`
- Logika ES Module: `hrms/src/main/resources/static/js/menus/profile.js`

Fitur wajib di halaman **Profil Saya**:
1. **Ringkasan Akun**: nama lengkap, username, email, role aktif, status MFA, dan perusahaan aktif.
2. **Foto Profil**: preview foto + upload ke `POST /api/v1/profile/photo` (validasi 2 MB, magic bytes JPEG/PNG/WebP, streaming proxy ber-header `nosniff` + `CSP: default-src 'none'; sandbox`, disimpan di RustFS).
3. **Switch Dark / Light Mode**: menggunakan mekanisme `theme.js` (`<html data-bs-theme="dark|light">` + `localStorage` + fallback `prefers-color-scheme`).
4. **Ganti / Reset Password**: form password lama + password baru + konfirmasi (patuh aturan panjang min 8 karakter, atau min 12 karakter untuk `SYSTEM_ADMIN`, `HR_ADMIN`, `PAYROLL_OFFICER`).
5. **Aktivasi MFA**: jika belum aktif, tampilkan QR Code (`qrDataUri`), `secretBase32`, dan input verifikasi OTP (`TOTP`). Jika sudah aktif, tampilkan status aktif & opsi kelola sesuai kebijakan keamanan.
6. **Tombol Logout (`Keluar`)**: POST `/logout` dengan header CSRF.

---

## 4. Kontrak API Terkait

| Endpoint | Method | Peran / Akses | Keterangan |
| :--- | :--- | :--- | :--- |
| `/api/v1/ui/context` | `GET` | Semua user terautentikasi | Mengembalikan `appTitle`, `appVersion`, `tenantCode`, `user` (`username`, `fullName`, `roles`, `mfaEnabled`, `hasProfilePhoto`), `allowedCompanies[]`, `companyCount`, `activeCompanyId`, `enabledModules`. |
| `/api/v1/dashboard` | `GET` | Semua user terautentikasi | Manifest ringan dashboard: `roleCode`, `activeCompanyId`, dan daftar `widgets[]` (`widgetKey`, `title`, `priority`) sesuai role & `module_toggle`. |
| `/api/v1/dashboard/widgets/{widgetKey}` | `GET` | Semua user terautentikasi (whitelist per role) | Lazy load data 1 widget dashboard (divalidasi `widgetKey` milik role & `companyId` anti-IDOR/BOLA). |
| `/api/v1/profile` | `GET` | Semua user terautentikasi (data sendiri) | Detail profil user yang sedang login. |
| `/api/v1/profile/change-password` | `POST` | Semua user terautentikasi (data sendiri) | Ganti password terverifikasi (wajib `Idempotency-Key` & validasi kebijakan password). |
| `/api/v1/profile/mfa/enroll/init` | `POST` | Semua user terautentikasi (data sendiri) | Generate `qrDataUri`, `secretBase32`, dan `otpauthUri` untuk aktivasi MFA. |
| `/api/v1/profile/mfa/enroll/confirm` | `POST` | Semua user terautentikasi (data sendiri) | Verifikasi kode OTP 6 digit untuk mengaktifkan MFA (`mfa_enabled = true`). |
| `/api/v1/profile/photo` | `GET` / `POST` | Semua user terautentikasi (data sendiri) | Streaming preview foto profil (`GET`) & upload foto profil (`POST` multipart). |

> [!IMPORTANT]
> Saat menambah atau mengubah menu baru di `hrms`, setiap fungsi `mount<NamaMenu>(contentEl, doc, uiContext)` **wajib** membaca `uiContext.activeCompanyId` bila data menu terikat perusahaan, dan **tidak** mengandalkan judul menu di header.

---

## 5. Catatan Debugging Cepat

- **Judul aplikasi / versi tidak berubah**: pastikan `APP_TITLE` dan `APP_VERSION` sudah di-export ke environment proses Spring Boot dan endpoint `GET /api/v1/ui/context` mengembalikan nilai terbaru.
- **Company switcher tidak muncul**: cek `allowedCompanies.length` pada respons `GET /api/v1/ui/context`. Sesuai standar UI adaptif, switcher hanya aktif jika user punya akses ke `> 1` perusahaan.
- **Peringatan landscape muncul di desktop pendek**: periksa aturan `@media` orientasi landscape agar tidak memblokir layar desktop lebar (gunakan kombinasi `orientation: landscape` dengan batas lebar/tinggi mobile atau `pointer: coarse`).
- **Menu tidak ikut berubah saat ganti perusahaan**: pastikan menu yang sedang aktif mendukung event/callback *reload* ketika `activeCompanyId` berubah di `app.js` (mis. memanggil ulang `mount<NamaMenu>` atau listener `hris:company-changed`).
- **Upload foto profil gagal**: cek batas ukuran (`2 MB`), magic bytes aktual file (`JPEG`/`PNG`/`WebP`), dan konektivitas RustFS (`/minio/health/live`).
