# Standar UI Grid, Dialog View, Dialog Edit & Token Visual — HRMS

> Dokumen ini menjadi acuan tunggal untuk **skala proporsi visual, palet tema Light/Dark, pola interaksi Grid → Dialog View → Dialog Edit**, serta helper UI terpusat pada aplikasi `hrms` (mengacu pada `GEMINI.md` §2.2 dan [`ui-shell-standards.md`](ui-shell-standards.md)).

---

## 1. Token Skala Visual, Proporsi & Tema (`static/css/app.css`)

Seluruh komponen wajib menggunakan CSS Custom Properties terpusat yang terikat ke atribut `<html data-bs-theme="light|dark">` (disinkronkan oleh `static/js/core/theme.js`):

### A. Palet Permukaan (Surface) & Kontras Light / Dark Mode

| Token CSS | Light Mode | Dark Mode | Peran Visual |
| :--- | :--- | :--- | :--- |
| `--bs-body-bg` / `--color-bg` | `#f4f6f9` | `#14171c` | Kanvas latar utama (sejuk tanpa silau di Light; charcoal tenang tanpa hitam pekat `#000` di Dark). |
| `--color-surface` | `#ffffff` | `#1c2026` | Permukaan utama kartu (`.card`), `.table-wrap`, `.app-sidebar`, `.modal-dialog`, dan `.app-footer` (1 tingkat di atas kanvas). |
| `--bs-tertiary-bg` / `--color-surface-subtle` | `#f8fafc` | `#232830` | Header tabel (`thead th`), kotak `.detail-item`, input `readonly`, dan panel sekunder lembut. |
| `--color-surface-hover` | `#f1f5f9` | `#262c35` | Hover baris tabel, item menu sidebar, dan opsi combobox. |
| `--navbar-bg` | `#16191f` | `#101318` | Header utama `navbar-dark` yang konsisten di kedua mode. |
| `--bs-body-color` / `--color-text` | `#0f172a` | `#e5e7eb` | Teks utama dengan kontras baca nyaman jangka panjang. |
| `--bs-secondary-color` / `--color-text-secondary` | `#475569` | `#9ca3af` | Label form, header tabel, dan subjudul halaman. |
| `--color-text-muted` | `#64748b` | `#8b949e` | Kode sekunder, metadata, dan placeholder (tetap lulus kontras WCAG AA). |
| `--bs-border-color` / `--color-border` | `#e2e8f0` | `#2a303a` | Garis pemisah tipis `1px` antar kartu/baris tabel. |
| `--color-border-strong` | `#cbd5e1` | `#3a4250` | Border input form, `.btn-outline`, dan chip netral (`.scope-chip`). |
| `--color-primary` (`--bs-primary-rgb`) | `#2563eb` (`37, 99, 235`) | `#3b82f6` (`59, 130, 246`) | **Hanya** untuk tombol aksi primer, indikator menu aktif, tautan utama, dan `:focus-visible`. |

### B. Skala Tipografi, Kontrol, Radius & Spacing

- **Tipografi**:
  - Body, input, dan tombol (`--fs-body`): **`0.875rem` (`14px`)**, `line-height: 1.5`.
  - Meta / teks monospasi / subjudul (`--fs-meta`): **`0.8125rem` (`13px`)**.
  - Header tabel (`--fs-table-head`): **`0.78125rem` (`12.5px`)**, `font-weight: 600`, `uppercase`.
  - Badge & label mikro (`--fs-badge`): **`0.75rem` (`12px`)** — **dilarang** memakai ukuran teks `< 12px`.
  - Subjudul panel/kartu (`--fs-section-title`): **`1rem` (`16px`)**, `font-weight: 600`.
  - Judul halaman `.menu-header h1` (`--fs-page-title`): **`1.3125rem` (`21px`)**, `font-weight: 600`, `line-height: 1.35`.
  - Angka KPI Dashboard (`--fs-kpi`): **`1.625rem` (`26px`)**, `font-weight: 700`, `tabular-nums`.
- **Kontrol, Icon & Radius**:
  - Ukuran icon menu/inline: **`16px`** (`--icon-md`) s.d. **`18px`** (`--icon-lg`).
  - Tinggi kontrol (`.btn`, `input`, `select`, `.combobox-input`): **`37px`** di desktop (`--control-h`), **`31px`** untuk `.btn-sm`, dan wajib **`>= 44×44 px`** (`--control-h-touch`) pada layar mobile (`< 768px`) atau perangkat sentuh (`pointer: coarse`).
  - Border radius: **`8px`** (`--radius-control`) untuk tombol/input/detail-item/chip, dan **`12px`** (`--radius-card`) untuk `.card`, `.table-wrap`, `.filter-panel`, serta `.modal-dialog`.
- **Spacing & Transisi**:
  - Padding kartu (`--card-pad`): **`18px`** di desktop (`16px` di mobile); gap antar panel (`--panel-gap`): **`16px`**; gap antar field form (`--form-gap`): **`12px`**; padding sel tabel: **`11px × 14px`** (tanpa *zebra-striping* agar tampilan tetap tenang).
  - Durasi transisi (`--transition-ui`): **`160ms cubic-bezier(0.4, 0, 0.2, 1)`** (otomatis dinonaktifkan saat `prefers-reduced-motion: reduce`).

---

## 2. Grid List (Padat, Tenang & Informatif)

1. **Kolom Minimal & Sel Komposit (`.cell-composite`)**:
   - Hindari terlalu banyak kolom terpisah; gabungkan informasi terkait secara vertikal dalam satu sel:
     - **Sel Data Utama**: kode entitas monospasi (`.cell-code` di baris atas) + **nama utama sebagai tautan** (`.grid-view-link`, tanpa garis bawah kecuali saat hover) + deskripsi ringkas (`.cell-desc`) bila diperlukan.
     - **Responsivitas Mobile (`< 768px`)**: sembunyikan kolom sekunder menggunakan `d-none d-md-table-cell` agar tabel bebas *horizontal overflow* di mode portrait.
     - **Perataan**: integer/count & status badge tunggal rata tengah (`.cell-center`); desimal/uang rata kanan (`.cell-right`, `tabular-nums`) **tanpa simbol mata uang** di dalam sel (informasi mata uang cukup di header kolom, mis. `Nominal (IDR)`).
2. **Tanpa Kolom Tombol Aksi (Klik Sepanjang Baris)**:
   - Dilarang menaruh kolom aksi (`Edit`/`Hapus`/`Cabut`) di dalam baris tabel grid.
   - Klik di **sepanjang baris (`<tr class="grid-row-clickable">`, `cursor: pointer`)** maupun pada tautan nama/data utama (`.grid-view-link` untuk fokus keyboard) langsung membuka **Dialog View** (*read-only*).
3. **Toolbar Aksi & Filter Wajib (dengan Ikon Bootstrap Icons Lokal)**:
   - **Tombol Tambah (`Tambah <Entitas>`)**: gunakan gaya tombol primer (`.btn-primary`) yang dilengkapi ikon Bootstrap Icons lokal (mis. `bi-plus-lg`) di kiri label agar langsung dikenali sebagai aksi utama.
   - **Tombol Filter**: desain menarik dan jelas statusnya dengan ikon Bootstrap Icons lokal (mis. `bi-funnel` / `bi-sliders`), indikator visual saat panel terbuka atau ada filter aktif, serta **badge jumlah filter aktif** yang kontras.
   - Setiap layar Grid List **wajib** menyediakan panel filter (`.filter-panel`) yang **disesuaikan dengan karakteristik datanya** (mis. pencarian teks kode/nama, status aktif/workflow, rentang tanggal/periode, atau relasi master seperti `Company`/`Site`/`Unit`/`Employee` menggunakan *searchable combobox* bila bervolume besar).
   - Panel filter default dalam keadaan terlipat, disertai tombol **Terapkan** dan **Reset Filter**.
4. **State Tabel Ramah (`renderGridState` & `renderList` di `template.js`)**:
   - Saat memuat data, hasil filter kosong, atau gagal panggil API, gunakan `renderGridState(tbody, ...)` untuk menampilkan pesan yang jelas beserta tombol pemulihan (**Reset Filter** atau **Coba Lagi**).
5. **Paging Wajib & Tinggi Tabel Mengisi Main Area**:
   - Setiap layar Grid List **wajib** menyediakan panel paging yang diletakkan di bawah grid sebagai **footer tabel** dan **menyatu** di dalam kontainer tabel (`.table-wrap`).
   - **Tinggi Tabel**: kontainer tabel wajib di-*expand* hingga mengisi tinggi sisa *main area* (badan tabel dapat di-*scroll* secara vertikal, sementara footer paging tetap menempel di bagian bawah tabel).
   - **Tata Letak Panel Paging**:
     - **Kiri**: informasi rentang & total data dengan format **`1 - 10 dari 2000 data`** (`tabular-nums`).
     - **Kanan**: pemilih **jumlah baris per halaman** diikuti kontrol navigasi **`[Prev] 1, 2, 3, 4 [Next]`**.
     - **Mobile (`< 768px`)**: deret nomor halaman (`1, 2, 3, 4`) **tidak perlu ditampilkan** — cukup tampilkan ringkasan data, pemilih jumlah baris per halaman, serta tombol **`[Prev]`** dan **`[Next]`**.

---

## 3. Siklus Dialog View & Dialog Edit (`crudDialog.js`)

```text
[Grid List]
   │ klik nama / data utama (.grid-view-link)
   ▼
[Dialog View] ──(klik Edit, jika role berwenang)──▶ [Dialog Edit]
   ▲                                                    │  │  │
   └───────────(klik Batal / tekan Esc)─────────────────┘  │  └──(klik ×)──▶ [Grid List]
                                                           │
                                                   (klik Simpan / Ctrl+S)──▶ [Grid List (refreshed)]
```

### A. Dialog View (Wajib *Read-Only*)
- **Dilarang ada editing data di Dialog View**:
  - Tidak boleh menempatkan input form, combobox tambah item, tombol tambah/hapus/nonaktifkan sub-item (termasuk tombol `×` pada chip), atau kontrol mutasi data lainnya di dalam badan Dialog View.
  - Data relasi atau cakupan tambahan (mis. *Allowed Sites*, *Allowed Companies*, daftar anggota, dsb.) pada Dialog View hanya ditampilkan dalam mode baca (*read-only*).
- **Header**: Judul detail + subjudul kode monospasi (opsional), tombol **Maximize/Restore** (desktop), dan tombol **`×`** (tutup ke grid).
- **Body**: Informasi ringkas multi-kolom (`.detail-grid` → `.detail-item`), chip relasi netral (`.scope-chip`) tanpa kontrol hapus, dan tabel anak/snapshot yang relevan.
- **Footer (bawah tengah — `.modal-footer-center`)**:
  - Tombol pemicu masuk ke Dialog Edit wajib menggunakan label standar **`Edit`** (jangan menggunakan variasi spesifik seperti *Edit Penempatan*, *Edit Detail*, atau *Ubah Data*; hanya muncul bila `canUpdate !== false` untuk role user).
  - Tombol aksi workflow resmi sesuai status & wewenang (`Approve` [`.btn-success`], `Minta Revisi` [`.btn-warning-outline`], `Reject` [`.btn-danger-outline`], `Invite User`, `Lock Payroll`, `Publish Slip`, dll.). Aksi `Minta Revisi`, `Reject`, `Reopen`, dan penonaktifan wajib meminta alasan audit melalui `promptReasonDialog(...)`.
- **Pengecualian Aksi di Dialog View**:
  - Aksi baca ter-audit tetap diperbolehkan selama bukan merupakan form/kontrol editing data (mis. **`Unmask`** untuk membuka masking NIK/PII).

### B. Dialog Edit / Create
- **Seluruh Editing Data Wajib di Dialog Edit**:
  - Semua perubahan data — baik atribut utama maupun relasi/cakupan tambahan — **wajib** dilakukan di dalam **Dialog Edit**.
  - Transisi dari Dialog View ke Dialog Edit menggunakan siklus `openCrudFlow` (satu *backdrop* persisten tanpa kedipan).
- **Header**: Judul menggunakan pola **`Edit <Entitas>`** (mis. `Edit Karyawan`) atau **`Tambah <Entitas>`**, tombol **Maximize/Restore**, dan tombol **`×`**.
- **Body**: Form terstruktur menggunakan grid 2 kolom responsif (`.form-grid`, otomatis 1 kolom pada `< 640px`, gunakan `.form-field-full` untuk field lebar penuh) serta `createSearchableCombobox(...)` bergaya *Select Trigger + Floating Search Popover* (input grup pencarian berikon kaca pembesar, baris meta jumlah data + checkbox **Hanya Aktif**, serta daftar opsi dengan Nama di kiri dan pill kode/`#ID` monospasi di kanan) untuk master bervolume besar.
- **Validasi Inline (`validateFormInline`)**:
  - Validasi wajib ditampilkan inline di bawah field (`.is-invalid` + `<p class="field-error" role="alert">`) termasuk pemetaan `field_errors[]` dari `ApiErrorResponse` backend, dan fokus otomatis diarahkan ke **field error pertama**.
- **Footer (`.modal-footer-split`)**:
  - **Kiri bawah**: Tombol **Hapus / Nonaktifkan** (hanya saat mode Edit dari View dan `canDelete === true`, wajib lewat `confirmAction` / `promptReasonDialog`).
  - **Kanan bawah**: Tombol **Batal** dan **Simpan** (dengan busy state `setButtonBusy` → disable tombol berkonflik, teks *"Menyimpan..."*, `aria-busy="true"`, dan `cursor: wait`).

---

## 4. Dimensi, Interaksi & Shortcut Keyboard

1. **Ukuran Proporsional & Stabil Tanpa Kedipan Backdrop**:
   - Satu backdrop persisten dipakai selama transisi **Dialog View ↔ Dialog Edit**; ukuran dialog dijaga **identik** di kedua mode agar mata pengguna tetap fokus:
     - **Default (`size: 'default'`)**: `width: min(860px, 94vw); height: min(82dvh, 740px)`.
     - **Lebar (`size: 'wide'` / `.is-wide`)**: `width: min(1140px, 95vw); height: min(86dvh, 840px)` (untuk detail lebar seperti snapshot Audit Log atau Payroll Run).
   - Di layar **mobile (`< 768px`)**, seluruh dialog CRUD otomatis tampil **full screen** (`100vw × 100dvh`).
2. **Draggable, Resizable & Maximize (Desktop `>= 768px`)**:
   - Dialog dapat digeser (*drag* melalui `.modal-header`), diubah ukurannya (*resize*), atau diperbesar penuh lewat tombol **Maximize / Restore**.
3. **Shortcut Keyboard, Modal Stack & Fokus (`ui.js`)**:
   - **`Ctrl+S` / `Cmd+S`**: `preventDefault()`, memicu tombol **Simpan** pada dialog teratas yang aktif dan tidak sedang *busy*.
   - **`Esc` (*Modal Stack*)**: menutup **hanya lapisan paling atas** dengan urutan prioritas: (1) dropdown *searchable combobox* yang sedang terbuka → (2) konfirmasi *"Buang perubahan?"* bila form *dirty* → (3) pada Dialog Edit kembali ke Dialog View; pada Dialog View/Create menutup ke Grid → (4) menutup popover perusahaan / offcanvas sidebar mobile.
   - **Pengembalian Fokus**: saat dialog ditutup kembali ke Grid, fokus keyboard otomatis dikembalikan ke tautan/tombol pemicu awal.
