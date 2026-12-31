# Manual Book Pengguna — HRMS (Back-Office)

Selamat datang di **Manual Book HRMS (Human Resource Management System)**. Panduan ini disusun untuk membantu pengguna non-teknis—mulai dari Tim HR, Tim Payroll, Atasan/Manajer, PIC Unit, Pengawas Klien, Auditor, hingga Admin Sistem—dalam mengoperasikan aplikasi HRMS sehari-hari secara aman dan tepat.

---

## Daftar Isi

1. **[Bab 1: Memulai & Navigasi Dasar](01-memulai.md)**  
   Cara login (termasuk *Ingat Saya*), lupa/reset password, aktivasi MFA, navigasi header & *Company Switcher*, sidebar sticky (pencarian menu, Dashboard, Logout), tampilan mobile, serta halaman **Profil Saya** (foto profil, mode gelap/terang, ganti password, MFA).
2. **[Bab 2: Dashboard & Peran Pengguna (Role)](02-dashboard-dan-role.md)**  
   Penjelasan ringkas 8 peran (*role*) pengguna, batasan wewenang masing-masing peran, serta gambaran Dashboard khusus per role.
3. **[Bab 3: Karyawan & Siklus Hidup](03-karyawan-dan-siklus-hidup.md)**  
   Panduan menu Manajemen Karyawan, Onboarding Karyawan, Karier & Promosi, Mutasi & Penempatan, Surat Peringatan (SP), serta Exit & Clearance.
4. **[Bab 4: Waktu & Kehadiran](04-waktu-dan-kehadiran.md)**  
   Panduan menu Shift & Jadwal Kerja, Absensi & Lembur, serta Cuti & Approval (termasuk alur *Approve*, *Minta Revisi*, dan *Reject*).
5. **[Bab 5: Kompensasi & Payroll](05-kompensasi-dan-payroll.md)**  
   Panduan menu Kompensasi & Benefit serta Penggajian & Pajak PPh 21 (TER, Pasal 17, *Lock/Reopen/Publish*, Slip Gaji PDF, Rekap KPP, dan Export Bank).
6. **[Bab 6: Master Data, Pengaturan Sistem & Audit](06-master-sistem-dan-audit.md)**  
   Panduan menu Master Organisasi & Lokasi, Kalender/Pay Group/Kebijakan (termasuk *Module Toggle*), Undangan Pengguna, serta Audit Log & Versioning.
7. **[Bab 7: FAQ & Troubleshooting](07-faq-dan-troubleshooting.md)**  
   Pertanyaan yang sering diajukan, arti pesan error umum (`400`, `403`, `409`, *timeout*), pintasan keyboard (`Ctrl+S`/`Cmd+S`, `Esc`), dan penanganan saat jaringan terputus.

---

## Cara Menggunakan Manual Ini

- **Ikuti langkah bernomor** (`1, 2, 3...`) untuk setiap alur kerja utama seperti menambah data, mengubah data, menghapus, menyetujui pengajuan, atau mengekspor laporan.
- Perhatikan kotak informasi khusus:
  - **NOTE (`Catatan`)**: informasi tambahan atau perilaku bawaan sistem.
  - **TIP (`Tips`)**: cara cepat atau praktik terbaik agar pekerjaan lebih efisien.
  - **WARNING (`Peringatan`)**: aturan penting atau aksi berdampak besar yang tidak dapat dibatalkan dengan mudah.

---

## Peta Peran Pengguna (Role)

Aplikasi HRMS membagi hak akses ke dalam **8 peran (role)** utama agar setiap pengguna hanya melihat dan mengerjakan data sesuai tanggung jawabnya:

| Peran (Role) | Fokus Utama |
| :--- | :--- |
| **`SYSTEM_ADMIN`** | Pengelolaan sistem penuh, pengaturan modul aktif (*module toggle*), undangan role sensitif, dan *override* darurat. |
| **`HR_ADMIN`** | Operasional HR harian: data karyawan, onboarding, karier, mutasi, SP, exit clearance, shift, absensi, cuti, dan struktur organisasi. |
| **`PAYROLL_OFFICER`** | Pengelolaan kompensasi, komponen gaji, *pay group*, perhitungan payroll, PPh 21, penerbitan slip gaji, dan export bank. |
| **`AUDITOR`** | Pemantauan *read-only* (hanya baca) terhadap seluruh log audit dan data HR/Payroll tanpa hak mengubah data. |
| **`MANAGER`** | Persetujuan cuti tim, pemantauan tugas onboarding/exit clearance unit, serta melihat riwayat karier/mutasi tim. |
| **`UNIT_PIC`** | Penyelesaian tugas onboarding dan *sign-off* item exit clearance yang ditugaskan ke unit kerjanya. |
| **`CLIENT_SUPERVISOR`** | Pengawasan operasional karyawan penempatan (*outsourcing*) di perusahaan klien (shift, absensi, exit clearance klien) tanpa akses data gaji/PII sensitif. |
| **`EMPLOYEE`** | Melihat jadwal shift, absensi/pengajuan cuti pribadi, serta mengakses halaman Profil Saya. |
