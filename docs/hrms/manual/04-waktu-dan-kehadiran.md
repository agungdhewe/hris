# Bab 4: Waktu & Kehadiran

Bab ini membahas pengelolaan jadwal kerja (shift), pemantauan absensi dan lembur, serta proses pengajuan dan persetujuan cuti.

---

## 4.1. Shift & Jadwal Kerja (`shift`)

Menu ini digunakan untuk mengatur pola jam kerja (termasuk *shift* lintas hari) dan menugaskannya ke karyawan.

1. **Membuat Master Shift** (`HR_ADMIN` / `SYSTEM_ADMIN`):
   - Buka menu **Shift & Jadwal Kerja**.
   - Klik **Tambah Shift**, isi kode, nama shift, jam masuk, jam keluar, serta tandai jika merupakan *shift* lintas hari.
   - Klik **Simpan**.
2. **Menugaskan Jadwal / Import CSV**:
   - Pilih karyawan atau gunakan fitur **Import Jadwal (CSV)** untuk penjadwalan massal.

[PENDING SCREENSHOT: Halaman Shift & Jadwal Kerja (`11-shift.png`)]

---

## 4.2. Absensi & Lembur (`attendance`)

Menu ini menampilkan catatan kehadiran harian (*clock-in* / *clock-out*), keterlambatan, pulang cepat, serta data lembur.

1. **Memantau & Menyaring Data**:
   - Buka menu **Absensi & Lembur**.
   - Gunakan panel **Filter** (klik untuk membuka panel filter yang terlipat) untuk menyaring berdasarkan tanggal, perusahaan/lokasi, atau karyawan.
2. **Koreksi Absensi**:
   - Klik baris data absensi untuk membuka **Dialog View**, lalu klik **Edit** untuk melakukan koreksi jam masuk/keluar disertai catatan alasan.
3. **Pengaturan Lokasi & Perangkat QR**:
   - `HR_ADMIN` dan `SYSTEM_ADMIN` dapat mengatur titik koordinat lokasi (*geofence*) dan perangkat QR absensi pada tab/bagian pengaturan absensi.

[PENDING SCREENSHOT: Halaman Absensi & Lembur (`12-absensi.png`)]

---

## 4.3. Cuti & Approval (`leave`)

Menu ini digunakan untuk mengelola jenis cuti, memantau saldo, mengajukan cuti (untuk diri sendiri), serta memproses persetujuan pengajuan cuti tim.

### Mengajukan Cuti
1. Buka menu **Cuti & Approval**.
2. Klik **Ajukan Cuti**, pilih jenis cuti, tanggal mulai, tanggal selesai, dan alasan.
3. Unggah lampiran jika diwajibkan (mis. surat sakit), lalu klik **Simpan**.

### Memproses Persetujuan (Approve / Minta Revisi / Reject)
Bagi Atasan (`MANAGER`) atau `HR_ADMIN`:
1. Buka pengajuan cuti yang berstatus **Menunggu Persetujuan (`PENDING`)** dengan mengklik nama/judul pengajuan.
2. Pada bagian bawah **Dialog View**, pilih salah satu tindakan:
   - **Approve** (hijau): menyetujui pengajuan cuti.
   - **Minta Revisi** (kuning/oranye): mengembalikan pengajuan ke karyawan untuk diperbaiki (status menjadi `NEED_REVISION`).
   - **Reject** (merah): menolak pengajuan cuti.

> [!WARNING]
> Saat memilih **Minta Revisi** atau **Reject**, Anda **wajib mengisi alasan/catatan**. Alasan ini akan tercatat di riwayat pengajuan dan terlihat oleh karyawan.

> [!NOTE]
> Jika suatu pengajuan melewati batas waktu persetujuan (*SLA `OVERDUE`*), `HR_ADMIN` dapat mengambil alih proses persetujuan tersebut.

[PENDING SCREENSHOT: Halaman Cuti & Approval (`13-cuti-approval.png`)]
