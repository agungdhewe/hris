# Bab 2: Dashboard & Peran Pengguna (Role)

Halaman **Dashboard** adalah halaman pertama yang Anda lihat setelah berhasil login. Isi dan kartu informasi (*widget*) pada Dashboard menyesuaikan secara otomatis dengan **peran (role)** Anda serta modul yang aktif di perusahaan.

---

## 2.1. Ringkasan 8 Peran Pengguna (RBAC)

1. **`SYSTEM_ADMIN` (Super Admin Tenant)**: mengelola seluruh modul, mengaktifkan/menonaktifkan fitur (*module toggle*), mengundang pengguna berprivilese tinggi, serta melakukan *override* darurat bila diperlukan.
2. **`HR_ADMIN` (Administrator HR)**: mengelola siklus hidup karyawan (data karyawan, onboarding, karier, mutasi, SP, exit clearance), waktu & kehadiran (shift, absensi, cuti), serta master organisasi/kebijakan HR.
3. **`PAYROLL_OFFICER` (Petugas Penggajian)**: mengelola kompensasi, komponen gaji, *pay group*, perhitungan payroll & pajak PPh 21, penerbitan slip gaji, dan export transfer bank.
4. **`AUDITOR` (Auditor Internal)**: memantau seluruh aktivitas sistem dan perubahan data sensitif melalui *Audit Log* secara *read-only* (hanya baca, tidak dapat mengubah data).
5. **`MANAGER` (Atasan Internal)**: memantau tim/unit kerjanya, menyetujui pengajuan cuti bawahan, serta memperbarui tugas onboarding dan *sign-off* exit clearance unit.
6. **`UNIT_PIC` (PIC Unit Kerja)**: menyelesaikan tugas onboarding dan melakukan *sign-off* item exit clearance yang menjadi tanggung jawab unitnya.
7. **`CLIENT_SUPERVISOR` (Pengawas Klien — *Outsourcing*)**: memantau operasional karyawan penempatan di perusahaan klien (jadwal shift, absensi, dan *sign-off* exit clearance klien) tanpa akses ke data gaji, SP, atau dokumen pribadi karyawan.
8. **`EMPLOYEE` (Karyawan)**: melihat saldo cuti, status pengajuan pribadi, jadwal shift, dan riwayat absensi pribadi.

---

## 2.2. Gambaran Dashboard per Role

| Role | Fokus Informasi di Dashboard |
| :--- | :--- |
| **`SYSTEM_ADMIN`** | Kesehatan sistem, ringkasan lintas modul/perusahaan, undangan pengguna tertunda, status *module toggle*, dan peringatan *override*. |
| **`HR_ADMIN`** | Jumlah karyawan aktif (*headcount*), pengajuan cuti `PENDING`/`OVERDUE`, proses onboarding & exit clearance aktif, serta SP aktif. |
| **`PAYROLL_OFFICER`** | Status periode & proses payroll (`DRAFT`, `CALCULATED`, `LOCKED`, `PUBLISHED`), jumlah karyawan per *pay group*, dan kesiapan hitung gaji. |
| **`AUDITOR`** | Aktivitas *audit log* 7 hari terakhir dan kejadian sensitif (*unmask* data, *export*, *override*). |
| **`MANAGER`** | Daftar anggota tim/unit, cuti yang menunggu persetujuan, serta tugas onboarding & *exit clearance* unit. |
| **`UNIT_PIC`** | Daftar tugas onboarding & item *exit clearance* unit yang masih berstatus `PENDING`. |
| **`CLIENT_SUPERVISOR`** | Daftar karyawan penempatan di perusahaan klien, jadwal shift aktif, dan item *exit clearance* klien. |
| **`EMPLOYEE`** | Sisa saldo cuti, status pengajuan terbaru, jadwal shift hari ini/berikutnya, dan status absensi hari ini. |

![Dashboard System Admin](images/02-dashboard-sysadmin.png)

> [!NOTE]
> Jika salah satu kartu (*widget*) di Dashboard gagal dimuat karena gangguan sementara, kartu tersebut akan menampilkan tombol **Coba Lagi** tanpa mengganggu kartu lainnya.

> [!TIP]
> [PENDING SCREENSHOT: Dashboard untuk role `HR_ADMIN`, `PAYROLL_OFFICER`, `AUDITOR`, `MANAGER`, `UNIT_PIC`, `CLIENT_SUPERVISOR`, dan `EMPLOYEE` dapat ditambahkan jika diperlukan.]
