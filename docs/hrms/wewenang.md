# Daftar Wewenang per Role — HRMS (Panduan Testing)

> Dokumen ini merangkum **apa yang boleh dilakukan** dan **apa yang wajib ditolak (`403 Forbidden`)** untuk setiap **8 role RBAC** di `hrms`, agar mudah digunakan saat *flight test* positif maupun negatif.
> Referensi terkait: [`menu-matrix.md`](menu-matrix.md), [`test-accounts.md`](test-accounts.md), dan [`ui-shell-standards.md`](ui-shell-standards.md).

---

## Ringkasan Cepat

- **Semua role** (setelah login penuh) **selalu berhak** mengakses:
  - Halaman **Dashboard** khusus miliknya (`GET /api/v1/dashboard` & widget yang diizinkan untuk rolenya).
  - Halaman **Profil Saya** (`/api/v1/profile/**`: lihat profil, upload foto profil, ganti password, aktivasi MFA, switch Dark/Light mode, logout).
  - **Company Switcher** hanya tampil jika user memiliki akses ke **`> 1` perusahaan** (`allowedCompanies.length > 1`).
- **Role wajib MFA & password min 12 karakter** (di `staging`/`production`, saat `MFA_ENFORCE=true`): `SYSTEM_ADMIN`, `HR_ADMIN`, `PAYROLL_OFFICER`.
- **Role password min 8 karakter**: `AUDITOR`, `MANAGER`, `UNIT_PIC`, `CLIENT_SUPERVISOR`, `EMPLOYEE`.

---

## 1. `SYSTEM_ADMIN` (Super Admin Tenant)

- **Akun testing**: `sysadmin` (`DEMO-CORP`, scope `TENANT` — seluruh perusahaan & lokasi)
- **Dashboard**: `dashboardSystemAdmin`
- **Wewenang (Boleh)**:
  - Akses penuh (`CRUD+`) ke seluruh **18 menu HRMS** pada tenant miliknya (termasuk `company`, `site`, `orgUnit`, dan `roleAccess`).
  - Satu-satunya role yang boleh mengelola entitas **`company` (Perusahaan)** (detail menampilkan pasangan perusahaan ↔ struktur organisasi `org_unit`).
  - Satu-satunya role yang boleh mengatur **Hak Akses Menu Dinamis (`roleAccess`)** untuk seluruh role di tenant (dengan guardrail anti-self-lockout).
  - Satu-satunya role yang boleh mengubah **`module_toggle`** (mengaktifkan/menonaktifkan modul).
  - Satu-satunya role yang boleh mengundang role sensitif (**`SYSTEM_ADMIN`**, **`HR_ADMIN`**, **`PAYROLL_OFFICER`**, **`AUDITOR`**) lewat `userInvitations`.
  - Satu-satunya role yang boleh melakukan **override darurat**:
    - *Override* blokir **`HARD_BLOCK` exit clearance**.
    - *Override* darurat **finalisasi payroll**.
  - Mengelola entitas level `company` / master sistem pada `masterOrg`.
  - Melihat **semua** `audit_log` lintas domain (HR, Payroll, Auth/Sistem) dan export CSV audit.
- **Batasan (Harus Ditolak)**:
  - Tidak boleh mengakses data **tenant lain** (wajib terisolasi RLS `app.tenant_id`).
  - Tidak boleh mengubah/menghapus baris `audit_log` (append-only di DB).
  - Tidak boleh mengakses widget dashboard di luar whitelist `SYSTEM_ADMIN` bila tidak terdaftar.

---

## 2. `HR_ADMIN` (Administrator HR)

- **Akun testing**: `budi.hr` (`DEMO-CORP`, scope `TENANT`)
- **Dashboard**: `dashboardHrAdmin`
- **Wewenang (Boleh)**:
  - `CRUD` penuh pada modul HR:
    - **Manajemen Karyawan** (termasuk upload/hapus dokumen & *unmask* PII — tercatat di `audit_log`).
    - **Onboarding Karyawan** (template & kasus).
    - **Karier & Promosi**.
    - **Mutasi & Penempatan**.
    - **Surat Peringatan (SP)**.
    - **Exit & Clearance** (pembuatan & pengelolaan kasus exit).
    - **Shift & Jadwal Kerja** (termasuk import CSV).
    - **Absensi & Lembur** (termasuk konfigurasi aturan lokasi & perangkat QR).
    - **Cuti & Approval** (kelola jenis cuti, penyesuaian saldo, pembatalan lewat hari-H, ambil alih step `OVERDUE`).
  - `CRUD` pada **Site / Lokasi Kerja (`site`)** dan **Struktur Organisasi (`orgUnit`)** (1 site/struktur = 1 perusahaan; `site` mendukung `employment_allowed_site` multi-site untuk absensi).
  - *Read-only* pada **Perusahaan (`company`)**.
  - `CRUD` pada **kalender libur, kebijakan SP, template exit clearance, pengumuman**, dan `policy_setting` domain HR.
  - Mengundang user **non-sensitif** (`MANAGER`, `UNIT_PIC`, `CLIENT_SUPERVISOR`, `EMPLOYEE`).
  - Membaca **`audit_log` domain HR**.
- **Batasan (Harus Ditolak `403`)**:
  - Tidak boleh membuat/mengubah/menonaktifkan **Perusahaan (`company`)**.
  - Tidak boleh mengakses/mengubah **Hak Akses Menu (`roleAccess`)**.
  - Tidak boleh mengakses **Kompensasi & Benefit** (`compensation`).
  - Tidak boleh mengakses **Penggajian & Pajak PPh 21** (`payroll`).
  - Tidak boleh mengubah **`module_toggle`** atau mengelola **`pay_group`**.
  - Tidak boleh mengundang **`SYSTEM_ADMIN`**, **`HR_ADMIN`**, **`PAYROLL_OFFICER`**, atau **`AUDITOR`**.
  - Tidak boleh melakukan **override darurat** exit clearance maupun finalisasi payroll.
  - Tidak boleh membaca `audit_log` domain **payroll** murni.

---

## 3. `PAYROLL_OFFICER` (Petugas Penggajian & Pajak)

- **Akun testing**: `siti.payroll` (`DEMO-CORP`, scope `EMPLOYER_COMPANY`, `company_id = 1` / `PT-NUSA`)
- **Dashboard**: `dashboardPayrollOfficer`
- **Wewenang (Boleh)**:
  - `CRUD` penuh pada **Kompensasi & Benefit** (`payroll_component`, `compensation_assignment`, import variabel).
  - `CRUD` penuh pada **Penggajian & Pajak PPh 21** (hitung, lock, reopen, adjust, publish slip, rekap KPP, export bank CSV).
  - `CRUD` pada **`pay_group`** dan `policy_setting` domain payroll.
  - Membaca data **Manajemen Karyawan** & dokumen (`READ`), serta aksi terkait **rekening bank / unmask** untuk kebutuhan payroll.
  - Membaca **Master Organisasi & Lokasi**, **Shift & Jadwal Kerja**, dan **Absensi & Lembur** (rekap/aksi terkait payroll).
  - Membaca **`audit_log` domain Payroll**.
  - Mengajukan/melihat **Cuti** milik sendiri (`Own`).
- **Batasan (Harus Ditolak `403`)**:
  - Tidak boleh membuat/mengubah/menghapus data karyawan, dokumen HR, onboarding, karier, mutasi, SP, atau exit clearance.
  - Tidak boleh mengubah **`module_toggle`**, kalender libur, kebijakan SP, atau template exit clearance.
  - Tidak boleh mengakses **Undangan Pengguna** (`userInvitations`).
  - Tidak boleh melakukan **override darurat** finalisasi payroll (khusus `SYSTEM_ADMIN`).
  - Tidak boleh membaca `audit_log` domain non-payroll.
  - Tidak boleh mengakses data perusahaan di luar `EMPLOYER_COMPANY` (`company_id = 1`).

---

## 4. `AUDITOR` (Auditor Internal / Read-Only)

- **Akun testing**: `auditor.demo` (`DEMO-CORP`, scope `TENANT`)
- **Dashboard**: `dashboardAuditor`
- **Wewenang (Boleh)**:
  - Membaca (**`R` / read-only**) seluruh **`audit_log`** (lintas domain) dan melakukan export CSV audit (tercatat sebagai `AUDIT_EXPORT`).
  - Membaca (`R`) **Manajemen Karyawan** & dokumen, **Shift & Jadwal Kerja**, **Absensi & Lembur**, **Kompensasi & Benefit**, **Penggajian & Pajak PPh 21**, **Master Organisasi & Lokasi**, dan **Kebijakan**.
  - Mengajukan/melihat **Cuti** milik sendiri (`Own`).
- **Batasan (Harus Ditolak `403`)**:
  - **Tidak boleh melakukan mutasi data apa pun** (`CREATE` / `UPDATE` / `DELETE` / `APPROVE` / `LOCK` / `REOPEN` / `PUBLISH` / `UPLOAD`).
  - Tidak boleh mengakses modul **Onboarding**, **Karier**, **Mutasi**, **SP**, **Exit Clearance**, dan **Undangan Pengguna**.

---

## 5. `MANAGER` (Atasan Internal)

- **Akun testing**: `andi.mgr` (`DEMO-CORP`, scope `UNIT`, `company_id = 1`, `unit_id = 3` / `TECH`)
- **Dashboard**: `dashboardManager`
- **Wewenang (Boleh)**:
  - **Onboarding Karyawan**: membaca & memperbarui status tugas onboarding milik unitnya.
  - **Exit & Clearance**: membaca & melakukan *sign-off* item clearance milik unitnya.
  - **Karier & Promosi** dan **Mutasi & Penempatan**: akses baca (`R`) sesuai cakupan unit/tim.
  - **Absensi & Lembur**: baca & aksi terbatas (`R/Act`) pada cakupan tim.
  - **Cuti & Approval**: memproses *approval* pengajuan cuti bawahan sesuai `approval_step`, serta mengelola pengajuan cuti milik sendiri.
- **Batasan (Harus Ditolak `403`)**:
  - Tidak boleh mengakses **Manajemen Karyawan** penuh, dokumen pribadi, NIK/NPWP/rekening, atau **SP**.
  - Tidak boleh mengakses **Kompensasi & Benefit** atau **Penggajian & Pajak PPh 21**.
  - Tidak boleh mengakses **Master Organisasi**, **Kebijakan**, **Undangan Pengguna**, atau **Audit Log**.
  - Tidak boleh membuat/mengubah SK karier, mutasi, kasus exit, atau template onboarding.

---

## 6. `UNIT_PIC` (PIC Unit Kerja)

- **Akun testing**: `pic.unit` (`DEMO-CORP`, scope `UNIT`, `company_id = 1`, `unit_id = 3` / `TECH`)
- **Dashboard**: `dashboardUnitPic`
- **Wewenang (Boleh)**:
  - **Onboarding Karyawan**: melihat & memperbarui status tugas onboarding yang ditugaskan ke unit PIC-nya.
  - **Exit & Clearance**: melihat & melakukan *sign-off* item clearance yang menjadi tanggung jawab unitnya.
  - **Absensi & Lembur**: akses baca/aksi terbatas sesuai cakupan sesi.
  - **Cuti**: pengajuan & riwayat milik sendiri (`Own`).
- **Batasan (Harus Ditolak `403`)**:
  - Tidak boleh memperbarui tugas onboarding / exit clearance milik **unit lain**.
  - Tidak boleh membuat kasus onboarding/exit atau mengubah template.
  - Tidak boleh mengakses **Manajemen Karyawan**, **Karier**, **Mutasi**, **SP**, **Kompensasi**, **Payroll**, **Master Organisasi/Kebijakan**, **Undangan Pengguna**, maupun **Audit Log**.

---

## 7. `CLIENT_SUPERVISOR` (Pengawas Klien — *Outsourcing*)

- **Akun testing**: `rina.client` (`DEMO-CORP`, scope `WORK_COMPANY`, `company_id = 2` / `PT-KLIEN`)
- **Dashboard**: `dashboardClientSupervisor`
- **Wewenang (Boleh)**:
  - **Manajemen Karyawan (khusus *supervisor-view*)**: hanya melihat data operasional karyawan penempatan di **`WORK_COMPANY`** (`PT-KLIEN`).
  - **Shift & Jadwal Kerja**: akses baca (`R`) terbatas pada `WORK_COMPANY` terkait.
  - **Absensi & Lembur**: akses baca/aksi terbatas pada `WORK_COMPANY` terkait.
  - **Exit & Clearance**: membaca & melakukan *sign-off* item clearance klien pada `WORK_COMPANY` terkait.
  - **Cuti**: pengajuan & riwayat milik sendiri (`Own`).
- **Batasan (Harus Ditolak `403`)**:
  - **DILARANG keras melihat data sensitif**: NIK, NPWP, rekening bank, dokumen pribadi, foto/file KTP/KK, **Surat Peringatan (SP)**, **Kompensasi**, dan **Payroll/Gaji** (termasuk di endpoint detail karyawan maupun dashboard widget!).
  - Tidak boleh melihat karyawan atau shift milik perusahaan lain (`PT-NUSA`) yang tidak ditempatkan di `PT-KLIEN`.
  - Tidak boleh mengakses **Onboarding**, **Karier**, **Mutasi**, **Master Organisasi/Kebijakan**, **Undangan Pengguna**, atau **Audit Log**.

---

## 8. `EMPLOYEE` (Karyawan Biasa)

- **Akun testing**: `dewi.swe` (`DEMO-CORP`, scope `OWN`)
- **Dashboard**: `dashboardEmployee`
- **Wewenang (Boleh)**:
  - **Profil Saya**: lihat profil, upload foto profil, ganti password, aktivasi MFA, switch Dark/Light mode.
  - **Shift & Jadwal Kerja**: melihat jadwal shift (`R`).
  - **Absensi & Lembur**: mencatat & melihat data absensi/lembur milik sendiri (`Own`).
  - **Cuti & Approval**: mengajukan & memantau riwayat/saldo cuti milik sendiri (`Own`).
- **Batasan (Harus Ditolak `403`)**:
  - Tidak boleh melihat/mengubah data karyawan lain, **Onboarding**, **Karier**, **Mutasi**, **SP**, **Exit Clearance**, **Kompensasi**, **Payroll**, **Master Organisasi/Kebijakan**, **Undangan Pengguna**, maupun **Audit Log**.
  - Tidak boleh mengakses widget dashboard milik role lain (`GET /api/v1/dashboard/widgets/{widgetKey}` di luar whitelist `EMPLOYEE`).

---

## Checklist Uji Negatif Prioritas (Wajib Dicoba saat Flight Test)

1. Login `budi.hr` (`HR_ADMIN`) → coba akses `/api/v1/payroll/**` atau ubah `module_toggle` → **harus `403`**.
2. Login `budi.hr` (`HR_ADMIN`) → coba undang user ber-role `SYSTEM_ADMIN` / `PAYROLL_OFFICER` / `AUDITOR` → **harus `403`**.
3. Login `siti.payroll` (`PAYROLL_OFFICER`) → coba buat/edit karyawan atau override finalisasi payroll → **harus `403`**.
4. Login `rina.client` (`CLIENT_SUPERVISOR`) → cek detail sensitif karyawan, NIK/NPWP/rekening, SP, atau payroll → **harus `403`** dan tidak muncul di dashboard.
5. Login `auditor.demo` (`AUDITOR`) → coba aksi mutasi (`POST`/`PUT`/`DELETE`) di modul mana pun → **harus `403`**.
6. Login `dewi.swe` (`EMPLOYEE`) → coba panggil `/api/v1/audit-logs` atau widget dashboard `SYSTEM_ADMIN` → **harus `403`**.
7. Uji `company switcher` / parameter `?companyId=` dengan ID perusahaan di luar cakupan role → **harus ditolak (`403`)**.
8. Login `budi.hr` (`HR_ADMIN`) → coba mutasi **`company`** atau akses **`roleAccess`** → **harus `403`**.
9. Login `sysadmin` (`SYSTEM_ADMIN`) → coba cabut akses `can_read`/`can_update` miliknya sendiri pada `roleAccess` → **harus ditolak (anti-lockout)**.
10. Uji absensi di `allowed_site` aktif karyawan → **diterima**; absensi di site di luar site utama & `allowed_site` → **ditolak**.
