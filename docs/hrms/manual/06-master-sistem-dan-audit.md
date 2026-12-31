# Bab 6: Master Data, Pengaturan Sistem & Audit

Bab ini menjelaskan pengaturan struktur organisasi, kebijakan perusahaan, undangan pengguna, serta pemantauan jejak audit.

---

## 6.1. Master Organisasi & Lokasi (`masterOrg`)

Menu ini dikelola oleh `HR_ADMIN` dan `SYSTEM_ADMIN` (khusus pengaturan level perusahaan/sistem tertentu hanya oleh `SYSTEM_ADMIN`):

1. **Perusahaan (*Company*)**: mengelola data entitas perusahaan (Internal maupun Klien untuk skenario *outsourcing*).
2. **Lokasi Kerja (*Site*)**: mengelola kantor pusat, cabang, atau lokasi kerja beserta kota, zona waktu (*timezone*), dan referensi UMK.
3. **Kantor Pajak (*Tax Office / KPP*)**: mengelola data KPP, NPWP cabang, dan NITKU untuk keperluan pelaporan pajak per lokasi.
4. **Unit & Jabatan**: mengelola struktur departemen/unit kerja dan daftar jabatan.

[PENDING SCREENSHOT: Halaman Master Organisasi & Lokasi (`16-master-org.png`)]

---

## 6.2. Kalender, Pay Group & Kebijakan (`masterPolicy`)

1. **Kalender Kerja & Hari Libur** (`HR_ADMIN` / `SYSTEM_ADMIN`): menambahkan daftar hari libur nasional dan cuti bersama perusahaan.
2. **Pay Group** (`PAYROLL_OFFICER` / `SYSTEM_ADMIN`): mengelompokkan karyawan berdasarkan jadwal/siklus penggajian.
3. **Kebijakan Perusahaan (`policy_setting`)**: mengatur aturan toleransi keterlambatan, kebijakan SP, template *exit clearance*, dan pengumuman.
4. **Module Toggle** (**Hanya `SYSTEM_ADMIN`**): mengaktifkan atau menonaktifkan modul tertentu (misalnya menjalankan sistem dalam mode *Payroll Only*).

[PENDING SCREENSHOT: Halaman Kalender, Pay Group & Kebijakan (`17-master-policy.png`)]

---

## 6.3. Undangan Pengguna (`userInvitations`)

Menu ini digunakan untuk mengundang pengguna baru agar dapat mengakses aplikasi HRMS/ESS:

1. Buka menu **Undangan Pengguna**.
2. Klik **Kirim Undangan**, masukkan nama, email, dan pilih **Peran (Role)** serta cakupan perusahaan/unitnya.
3. Klik **Kirim**. Pengguna akan menerima tautan aktivasi akun melalui email.

> [!WARNING]
> **`HR_ADMIN`** hanya dapat mengundang peran operasional (`MANAGER`, `UNIT_PIC`, `CLIENT_SUPERVISOR`, `EMPLOYEE`). Hanya **`SYSTEM_ADMIN`** yang berhak mengundang peran sensitif (`SYSTEM_ADMIN`, `HR_ADMIN`, `PAYROLL_OFFICER`, `AUDITOR`).

[PENDING SCREENSHOT: Halaman Undangan Pengguna (`18-undangan-pengguna.png`)]

---

## 6.4. Audit Log & Versioning (`auditLog`)

Menu ini bersifat **hanya baca (*read-only*)** untuk memantau seluruh aktivitas penting di sistem:
- **`SYSTEM_ADMIN` & `AUDITOR`**: dapat melihat seluruh log lintas domain (HR, Payroll, Autentikasi/Sistem) dan melakukan **Export CSV**.
- **`HR_ADMIN`**: hanya dapat melihat log domain HR.
- **`PAYROLL_OFFICER`**: hanya dapat melihat log domain Payroll.

Gunakan **Filter** tanggal, jenis aksi (mis. `UNMASK`, `EXPORT`, `OVERRIDE`, `DELETE`), atau nama pengguna untuk menelusuri riwayat perubahan.

[PENDING SCREENSHOT: Halaman Audit Log (`19-audit-log.png`)]
