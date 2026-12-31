# Bab 5: Kompensasi & Payroll

Bab ini ditujukan khusus untuk **`PAYROLL_OFFICER`** dan **`SYSTEM_ADMIN`** (serta **`AUDITOR`** untuk akses baca). Peran lain seperti `HR_ADMIN`, `MANAGER`, dan `EMPLOYEE` tidak memiliki akses ke menu ini.

---

## 5.1. Kompensasi & Benefit (`compensation`)

Menu ini digunakan untuk mengatur komponen gaji dan tunjangan/potongan per karyawan.

1. **Mengelola Komponen Gaji**:
   - Buka menu **Kompensasi & Benefit**.
   - Tambah atau ubah komponen (Gaji Pokok, Tunjangan Tetap, Tunjangan Tidak Tetap, Potongan) sesuai kebijakan perusahaan.
2. **Menetapkan Kompensasi Karyawan**:
   - Pilih karyawan melalui *searchable combobox*, masukkan nominal komponen gaji (sistem menjaga ketelitian desimal secara otomatis), lalu klik **Simpan**.
3. **Import Variabel Payroll**:
   - Untuk komponen tidak tetap (seperti bonus, komisi, atau potongan koperasi), gunakan fitur **Import Variabel** (maksimal ukuran file **10 MB**).

[PENDING SCREENSHOT: Halaman Kompensasi & Benefit (`14-kompensasi.png`)]

---

## 5.2. Penggajian & Pajak PPh 21 (`payroll`)

Menu ini mengelola seluruh siklus penggajian bulanan mulai dari perhitungan hingga penerbitan slip gaji.

### Langkah-Langkah Siklus Payroll
1. **Membuat / Membuka Periode Payroll**:
   - Buka menu **Penggajian & Pajak PPh 21**.
   - Pilih **Pay Group** dan periode bulan/tahun yang akan diproses.
2. **Menjalankan Perhitungan (*Calculate*)**:
   - Klik **Hitung Payroll**. Sistem akan menghitung gaji pokok, tunjangan, lembur, potongan absensi/SP, BPJS, serta pajak **PPh 21** (mendukung metode **TER** maupun **Pasal 17**).
   - Periksa hasil perhitungan pada tabel rincian (*payroll lines*). Jika ada penyesuaian atau rapel, lakukan penyesuaian sebelum mengunci periode.
3. **Mengunci Periode (*Lock Period*)**:
   - Setelah seluruh angka dipastikan benar, klik **Lock Payroll**.
   - Jika ada kesalahan setelah dikunci, Anda dapat menggunakan **Reopen Payroll** (disertai alasan audit) sebelum slip diterbitkan.
4. **Menerbitkan Slip Gaji (*Publish Slip*)**:
   - Klik **Publish Slip** agar slip gaji PDF tersedia dan dapat diunduh oleh karyawan di aplikasi ESS.
5. **Laporan & Export**:
   - **Slip Gaji PDF**: unduh slip gaji per karyawan.
   - **Rekap KPP**: unduh rekapitulasi pajak per kantor pajak (`tax_office`).
   - **Export Bank (CSV)**: unduh file transfer bank untuk proses pembayaran gaji.

> [!WARNING]
> Aksi **Lock Payroll**, **Reopen Payroll**, dan **Publish Slip** berdampak besar. Sistem akan menampilkan **dialog konfirmasi beserta ringkasan dampak** sebelum Anda melanjutkan.

> [!NOTE]
> Jika terdapat karyawan keluar yang masih memiliki item *Hard Block* pada **Exit & Clearance**, finalisasi payroll karyawan tersebut akan tertahan kecuali dilakukan **override darurat** oleh **`SYSTEM_ADMIN`**.

[PENDING SCREENSHOT: Halaman Penggajian & Pajak PPh 21 (`15-payroll.png`)]
