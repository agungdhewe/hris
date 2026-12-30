# Draft Kerangka Manual Book — HRMS (Back-Office)

> **Target Pengguna**: Tim HR (`HR Admin`), Tim Payroll (`Payroll Officer`), Atasan/Manajer (akses back-office jika ada), `Auditor`, dan `System Admin`.  
> **Tujuan**: Panduan praktis langkah-demi-langkah penggunaan aplikasi **HRMS** untuk operasional sehari-hari.  
> **Status**: Draft Kerangka (belum termasuk *screenshot*).

---

## Bab 1. Pengenalan & Akses Awal
1.1. Tentang Aplikasi HRMS  
1.2. Cara Login & Autentikasi (termasuk MFA untuk peran berprivilese tinggi)  
1.3. Mengenal Tampilan Utama (Navbar, Sidebar, Pemilih Perusahaan/Site jika multi-company)  
1.4. Cara Menggunakan Tabel Data (Grid), Pencarian, Filter, & Paginasi  
1.5. Cara Menggunakan Dialog View, Dialog Edit, & Konfirmasi Aksi  

## Bab 2. Pengaturan Master Data & Kebijakan (`master-org` & `master-policy`)
2.1. Mengelola Perusahaan, Site/Cabang, & Kantor Pajak (`tax_office`)  
2.2. Mengelola Struktur Organisasi (Unit & Jabatan)  
2.3. Mengelola Kalender Kerja & Hari Libur Nasional/Perusahaan  
2.4. Mengelola Kebijakan Cuti, Absensi, Toleransi Keterlambatan, & Parameter Payroll  
2.5. Mengelola Undangan & Akun Pengguna (`user-invitations`)  

## Bab 3. Manajemen Karyawan & Onboarding
3.1. Menambah & Mengelola Data Karyawan (`employee`: data pribadi, kontrak kerja, penempatan)  
3.2. Mengelola Dokumen Sensitif Karyawan (KTP, KK, Foto Profil, dll.)  
3.3. Proses Onboarding Karyawan Baru (`onboarding`: checklist pra-masuk, verifikasi dokumen, aset/akses)  
3.4. Penanganan Rehire & Status *Bench/Idle* (khusus skenario *outsourcing*)  

## Bab 4. Shift & Absensi
4.1. Membuat & Mengatur Jadwal Shift (`shift`, termasuk shift lintas hari & rotasi)  
4.2. Memantau Data Absensi Harian (`attendance`: clock-in/out, keterlambatan, pulang cepat)  
4.3. Melakukan Koreksi Absensi & Rekonsiliasi  
4.4. Mengelola Data Lembur (`overtime`)  

## Bab 5. Cuti & Izin (`leave`)
5.1. Mengelola Jenis Cuti & Saldo Awal  
5.2. Memantau Pengajuan Cuti/Izin dari Karyawan  
5.3. Proses Persetujuan (*Approve*, *Minta Revisi*, *Reject*) di Back-Office  
5.4. Penyesuaian Saldo Cuti & Cuti *Advance*  

## Bab 6. Pergerakan Karier, Mutasi, Surat Peringatan & Exit
6.1. Mencatat Riwayat Karier (`career`: promosi, demosi, perubahan status kerja)  
6.2. Mengelola Mutasi Unit/Lokasi/Jabatan/Atasan (`mutation`)  
6.3. Mengelola Surat Peringatan (`disciplinary`: penerbitan, masa berlaku, dampak)  
6.4. Proses Resign/Terminasi & *Exit Clearance* (`exit-clearance`: checklist lintas departemen hingga final)  

## Bab 7. Kompensasi, Benefit & Payroll
7.1. Mengatur Komponen Kompensasi & Benefit Karyawan (`compensation-benefit`)  
7.2. Menjalankan Siklus Payroll (`payroll`: kalkulasi, pengecekan hasil, penyesuaian/rapel)  
7.3. Mengunci Periode Payroll (*Lock Period*) & Finalisasi  
7.4. Menerbitkan Slip Gaji (*Publish Slip*)  

## Bab 8. Audit Log & Riwayat Perubahan (`audit-log`)
8.1. Memantau Aktivitas & Perubahan Data Sensitif  
8.2. Memfilter & Mengekspor Laporan Audit  

## Lampiran
- Daftar Istilah (Glosarium)  
- FAQ & Pemecahan Masalah Umum (Kendala Login, Data Tidak Muncul, Error Simpan)
