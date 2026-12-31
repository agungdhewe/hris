# Bab 3: Karyawan & Siklus Hidup

Bab ini menjelaskan cara mengelola data karyawan sejak mulai bergabung (*onboarding*), perkembangan karier, mutasi, surat peringatan, hingga proses keluar (*exit clearance*).

> [!NOTE]
> Pada semua tabel data di HRMS, klik **nama/judul utama** (tautan berwarna) untuk membuka **Dialog View** (detail data). Dari Dialog View, Anda dapat menekan tombol **Edit** untuk mengubah data.

---

## 3.1. Manajemen Karyawan (`employee`)

Menu ini digunakan oleh `HR_ADMIN` dan `SYSTEM_ADMIN` untuk mengelola data induk karyawan, hubungan kerja (*employment*), penempatan (*assignment*), serta dokumen sensitif.

### Menambah Karyawan Baru
1. Buka menu **Manajemen Karyawan** di sidebar.
2. Klik tombol **Tambah Karyawan**.
3. Lengkapi data pribadi (Nama Lengkap, NIK, kontak, alamat) dan data hubungan kerja (Perusahaan Pemberi Kerja, status kontrak, tanggal bergabung).
4. Lengkapi penempatan kerja (Perusahaan Kerja/Klien, Site/Lokasi, Unit, Jabatan, Atasan Langsung).
5. Klik **Simpan** (atau tekan `Ctrl+S` / `Cmd+S`).

### Mengubah & Menghapus Data Karyawan
1. Klik nama karyawan pada tabel untuk membuka **Dialog View**.
2. Klik **Edit**, lakukan perubahan yang diperlukan, lalu klik **Simpan**.
3. Untuk menghapus data (jika diizinkan), buka **Dialog Edit**, klik **Hapus** di pojok kiri bawah, lalu konfirmasi pada dialog yang muncul.

### Mengelola Dokumen Sensitif (KTP, KK, NPWP, Foto)
1. Buka detail karyawan, lalu pilih bagian/tab **Dokumen**.
2. Klik **Unggah Dokumen**, pilih jenis dokumen dan file (maksimal **5 MB** untuk dokumen, **2 MB** untuk foto profil).
3. Data sensitif seperti NIK, NPWP, dan rekening bank ditampilkan dalam kondisi tertutup (*masked*). Klik tombol **Tampilkan (Unmask)** jika Anda berwenang; setiap aksi *unmask* akan tercatat di **Audit Log**.

> [!NOTE]
> Untuk peran **`CLIENT_SUPERVISOR`** (skenario *outsourcing*), tampilan Manajemen Karyawan hanya menampilkan data operasional karyawan yang ditempatkan di perusahaan klien terkait—tanpa NIK, NPWP, rekening bank, dokumen pribadi, atau gaji.

[PENDING SCREENSHOT: Halaman Manajemen Karyawan (`05-manajemen-karyawan.png`)]

---

## 3.2. Onboarding Karyawan (`onboarding`)

Menu ini membantu memastikan seluruh persiapan karyawan baru (verifikasi dokumen, pembuatan akun, penyerahan aset/akses) berjalan terstruktur.

1. **Membuat Kasus Onboarding** (`HR_ADMIN` / `SYSTEM_ADMIN`): buka menu **Onboarding Karyawan**, klik **Tambah**, pilih karyawan dan template onboarding, lalu klik **Simpan**.
2. **Memperbarui Tugas Onboarding** (`MANAGER` / `UNIT_PIC` / `HR_ADMIN`): buka kasus onboarding terkait, ubah status tugas yang menjadi tanggung jawab unit Anda menjadi **Selesai**, lalu simpan.

[PENDING SCREENSHOT: Halaman Onboarding Karyawan (`06-onboarding.png`)]

---

## 3.3. Karier & Promosi (`career`)

Menu ini mencatat riwayat perubahan karier karyawan seperti promosi, demosi, atau perubahan status kepegawaian.

1. Buka menu **Karier & Promosi**.
2. Klik **Tambah**, pilih karyawan, jenis perubahan karier, jabatan/level baru, serta **Tanggal Efektif**.
3. Unggah dokumen pendukung (mis. SK) bila ada, lalu klik **Simpan**.

> [!NOTE]
> `MANAGER` hanya memiliki akses baca (*read-only*) pada menu Karier & Promosi untuk melihat riwayat timnya.

[PENDING SCREENSHOT: Halaman Karier & Promosi (`07-karier.png`)]

---

## 3.4. Mutasi & Penempatan (`mutation`)

Menu ini digunakan untuk memindahkan karyawan antar unit, lokasi kerja (*site*), jabatan, atasan, atau perusahaan kerja (pada skenario *outsourcing* / *group*).

1. Buka menu **Mutasi & Penempatan**.
2. Klik **Tambah**, pilih karyawan, tujuan penempatan baru (Unit, Lokasi, Jabatan, Atasan), dan **Tanggal Efektif**.
3. Klik **Simpan**.

[PENDING SCREENSHOT: Halaman Mutasi & Penempatan (`08-mutasi.png`)]

---

## 3.5. Surat Peringatan / SP (`disciplinary`)

Menu ini dikelola oleh `HR_ADMIN` dan `SYSTEM_ADMIN` untuk mencatat pelanggaran dan penerbitan Surat Peringatan (SP1, SP2, SP3, dll. sesuai kebijakan perusahaan).

1. Buka menu **Surat Peringatan (SP)**.
2. Klik **Tambah**, pilih karyawan, level SP, tanggal berlaku, masa berlaku, dan keterangan/alasan.
3. Unggah dokumen SP bila tersedia, lalu klik **Simpan**.

[PENDING SCREENSHOT: Halaman Surat Peringatan (`09-surat-peringatan.png`)]

---

## 3.6. Exit & Clearance (`exitClearance`)

Menu ini menangani proses pengunduran diri (*resign*) atau terminasi karyawan hingga seluruh kewajiban lintas departemen (*clearance*) selesai.

1. **Membuat Kasus Exit** (`HR_ADMIN` / `SYSTEM_ADMIN`): buka menu **Exit & Clearance**, klik **Tambah**, pilih karyawan, alasan keluar, tanggal efektif keluar, dan template clearance.
2. **Sign-Off Clearance** (`MANAGER`, `UNIT_PIC`, `CLIENT_SUPERVISOR`, `HR_ADMIN`): buka kasus exit terkait, periksa item checklist milik unit/peran Anda (mis. pengembalian laptop, kartu akses, serah terima pekerjaan), lalu klik **Selesai / Sign-Off**.
3. **Override Darurat**: jika terdapat item *Hard Block* yang menghalangi finalisasi payroll, hanya **`SYSTEM_ADMIN`** yang dapat melakukan *override* darurat disertai alasan.

> [!WARNING]
> Selama item *clearance* yang bersifat wajib (*Hard Block*) belum selesai, proses finalisasi gaji terakhir karyawan dapat tertahan oleh sistem.

[PENDING SCREENSHOT: Halaman Exit & Clearance (`10-exit-clearance.png`)]
