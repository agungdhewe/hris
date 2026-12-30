# Matrix Menu vs Role — HRMS

> Dokumen ini memetakan hak akses seluruh **15 menu HRMS** terhadap **8 role RBAC** berdasarkan implementasi backend saat ini (`Controller → Service`) dan konfigurasi sidebar di [`hrms/src/main/resources/static/js/core/app.js`](../../hrms/src/main/resources/static/js/core/app.js).

---

## Legenda Akses

| Simbol | Arti |
| :--- | :--- |
| **`CRUD+`** | Akses penuh termasuk aksi khusus/override darurat (`SYSTEM_ADMIN`) |
| **`CRUD`** | Baca + buat/ubah/proses transaksi atau konfigurasi sesuai cakupan (*data scoping*) |
| **`R/Act`** | Baca + aksi terbatas (mis. *update task/sign-off* milik unitnya, *approval*, atau *submit* milik sendiri) |
| **`R`** | *Read-only* (tanpa mutasi data) |
| **`R (Ops)`** | *Read-only* operasional terbatas pada `WORK_COMPANY` (tanpa NIK/NPWP/rekening/dokumen/SP/gaji) |
| **`Own`** | Hanya data & pengajuan milik sendiri |
| **`—`** | Tidak ada akses (backend menolak dengan `403 Forbidden`) |

---

## Matrix 15 Menu vs 8 Role

### 1. Karyawan & Siklus Hidup

| Menu (`id`) | `module_toggle` | `SYSTEM_ADMIN` | `HR_ADMIN` | `PAYROLL_OFFICER` | `AUDITOR` | `MANAGER` | `UNIT_PIC` | `CLIENT_SUPERVISOR` | `EMPLOYEE` |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Manajemen Karyawan** (`employee`) | `employee` | `CRUD+` | `CRUD` | `R/Act`*1* | `R` | `—` | `—` | `R (Ops)`*2* | `—` |
| **Onboarding Karyawan** (`onboarding`) | `onboarding` | `CRUD` | `CRUD` | `—` | `—` | `R/Act`*3* | `R/Act`*3* | `—` | `—` |
| **Karier & Promosi** (`career`) | `career` | `CRUD` | `CRUD` | `—` | `—` | `R`*4* | `—` | `—` | `—` |
| **Mutasi & Penempatan** (`mutation`) | `mutation` | `CRUD` | `CRUD` | `—` | `—` | `R`*4* | `—` | `—` | `—` |
| **Surat Peringatan (SP)** (`disciplinary`) | `disciplinary` | `CRUD` | `CRUD` | `—` | `—` | `—` | `—` | `—` | `—` |
| **Exit & Clearance** (`exitClearance`) | `exit-clearance` | `CRUD+`*5* | `CRUD` | `—` | `—` | `R/Act`*6* | `R/Act`*6* | `R/Act`*6* | `—` |

### 2. Waktu & Kehadiran

| Menu (`id`) | `module_toggle` | `SYSTEM_ADMIN` | `HR_ADMIN` | `PAYROLL_OFFICER` | `AUDITOR` | `MANAGER` | `UNIT_PIC` | `CLIENT_SUPERVISOR` | `EMPLOYEE` |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Shift & Jadwal Kerja** (`shift`) | `shift` | `CRUD` | `CRUD` | `R` | `R` | `—` | `—` | `R (Ops)`*7* | `R` |
| **Absensi & Lembur** (`attendance`) | `attendance` | `CRUD`*8* | `CRUD`*8* | `R/Act` | `R` | `R/Act` | `R/Act` | `R/Act` | `Own`*8* |
| **Cuti & Approval** (`leave`) | `leave` | `CRUD`*9* | `CRUD`*9* | `Own` | `Own` | `R/Act`*9* | `Own` | `Own` | `Own` |

### 3. Kompensasi & Payroll

| Menu (`id`) | `module_toggle` | `SYSTEM_ADMIN` | `HR_ADMIN` | `PAYROLL_OFFICER` | `AUDITOR` | `MANAGER` | `UNIT_PIC` | `CLIENT_SUPERVISOR` | `EMPLOYEE` |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Kompensasi & Benefit** (`compensation`) | `compensation-benefit` | `CRUD` | `—` | `CRUD` | `R` | `—` | `—` | `—` | `—` |
| **Penggajian & Pajak PPh 21** (`payroll`) | `payroll` | `CRUD+`*10* | `—` | `CRUD` | `R` | `—` | `—` | `—` | `—` |

### 4. Master & Sistem

| Menu (`id`) | `module_toggle` | `SYSTEM_ADMIN` | `HR_ADMIN` | `PAYROLL_OFFICER` | `AUDITOR` | `MANAGER` | `UNIT_PIC` | `CLIENT_SUPERVISOR` | `EMPLOYEE` |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Master Organisasi & Lokasi** (`masterOrg`) | `master-policy` | `CRUD+`*11* | `CRUD` | `R` | `R` | `—` | `—` | `—` | `—` |
| **Kalender, Pay Group & Kebijakan** (`masterPolicy`) | `master-policy` | `CRUD+`*12* | `CRUD`*12* | `R/Act`*12* | `R` | `—` | `—` | `—` | `—` |
| **Undangan Pengguna** (`userInvitations`) | `master-policy` | `CRUD+`*13* | `CRUD`*13* | `—` | `—` | `—` | `—` | `—` | `—` |
| **Audit Log & Versioning** (`auditLog`) | `audit-versioning` | `R` (all) | `R` (domain HR) | `R` (domain Payroll) | `R` (all) | `—` | `—` | `—` | `—` |

---

## Catatan Penting per Poin

- `*1` **`PAYROLL_OFFICER` pada `employee`**: dapat membaca data karyawan & dokumen (`READ`), serta aksi terkait payroll/rekening bank (`unmask`/rekening) tanpa melakukan mutasi karyawan/dokumen HR.
- `*2` **`CLIENT_SUPERVISOR` pada `employee`**: diblokir dari detail sensitif karyawan (`403`); hanya boleh mengakses endpoint *supervisor-view* operasional pada `WORK_COMPANY` terkait.
- `*3` **`MANAGER` & `UNIT_PIC` pada `onboarding`**: dapat membaca dan memperbarui status tugas onboarding milik unit/PIC-nya; pembuatan/manajemen template & kasus hanya `SYSTEM_ADMIN` / `HR_ADMIN`.
- `*4` **`MANAGER` pada `career` & `mutation`**: hanya akses baca (bukan mutasi SK/data efektif).
- `*5` **`SYSTEM_ADMIN` pada `exitClearance`**: satu-satunya role yang boleh melakukan **override darurat** exit clearance.
- `*6` **`MANAGER`, `UNIT_PIC`, `CLIENT_SUPERVISOR` pada `exitClearance`**: dapat membaca & melakukan *sign-off* item clearance sesuai cakupan perannya; pengelolaan kasus exit hanya `SYSTEM_ADMIN` / `HR_ADMIN`.
- `*7` **`CLIENT_SUPERVISOR` pada `shift`**: akses baca dibatasi pada `WORK_COMPANY` terkait.
- `*8` **`attendance`**: konfigurasi aturan lokasi/perangkat QR hanya `SYSTEM_ADMIN` & `HR_ADMIN`; pencatatan absensi/koreksi mengikuti konteks sesi & `employment_id`.
- `*9` **`leave`**: kelola jenis cuti, penyesuaian saldo, & pembatalan lewat hari-H hanya `SYSTEM_ADMIN` / `HR_ADMIN`; approval mengikuti `approval_step` (dan `HR_ADMIN` dapat mengambil alih step `OVERDUE`).
- `*10` **`SYSTEM_ADMIN` pada `payroll`**: satu-satunya role yang boleh melakukan **override darurat** finalisasi payroll (mis. blokir `HARD_BLOCK` exit clearance).
- `*11` **`masterOrg`**: aksi tertentu (mis. level entitas `company`/pengaturan sistem tertentu) dibatasi khusus `SYSTEM_ADMIN`; `HR_ADMIN` mengelola struktur organisasi & lokasi lainnya.
- `*12` **`masterPolicy`**:
  - `module_toggle`: **hanya `SYSTEM_ADMIN`**.
  - `pay_group`: **`SYSTEM_ADMIN` & `PAYROLL_OFFICER`**.
  - Kalender libur, kebijakan SP, template exit clearance, & pengumuman: **`SYSTEM_ADMIN` & `HR_ADMIN`**.
  - `policy_setting`: `SYSTEM_ADMIN` penuh; `HR_ADMIN` / `PAYROLL_OFFICER` sesuai domain.
- `*13` **`userInvitations`**: `SYSTEM_ADMIN` boleh mengundang **semua role**; `HR_ADMIN` **tidak** boleh mengundang `SYSTEM_ADMIN`, `HR_ADMIN`, `PAYROLL_OFFICER`, atau `AUDITOR`.

---

## Temuan Sinkronisasi Frontend Sidebar

> [!NOTE]
> Saat dokumen ini dibuat, sidebar di [`app.js`](../../hrms/src/main/resources/static/js/core/app.js#L189-L194) baru menyaring menu berdasarkan **`module_toggle`**, belum berdasarkan **`role`**. Proteksi penuh tetap berjalan di backend (`403 Forbidden`), namun disarankan menambahkan penyaringan visibilitas menu per role di frontend agar user seperti `EMPLOYEE`, `CLIENT_SUPERVISOR`, atau `AUDITOR` tidak melihat menu yang tidak berhak mereka akses.
