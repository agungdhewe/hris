# Bab 7: FAQ & Troubleshooting

Bab ini berisi jawaban atas pertanyaan yang sering diajukan serta panduan cepat saat menemui kendala teknis.

---

## 7.1. Pintasan Keyboard (*Keyboard Shortcuts*)

Untuk mempercepat pekerjaan Anda di desktop:
- **`Ctrl + S`** (Windows/Linux) atau **`Cmd + S`** (Mac): langsung menyimpan formulir pada **Dialog Edit/Create** yang sedang aktif.
- **`Esc`**: menutup lapisan paling atas secara berurutan—menutup daftar pilihan (*dropdown*) yang terbuka terlebih dahulu, atau menutup dialog teratas (jika ada perubahan yang belum disimpan, sistem akan menanyakan konfirmasi *"Buang perubahan?"*).

---

## 7.2. Arti Pesan Error Umum

| Kode / Pesan | Arti | Tindakan yang Harus Dilakukan |
| :--- | :--- | :--- |
| **`400 Bad Request`** | Data yang Anda masukkan tidak valid atau ada kolom wajib yang belum diisi. | Periksa pesan error berwarna merah di bawah kolom formulir, perbaiki isiannya, lalu simpan ulang. |
| **`403 Forbidden`** | Akun Anda tidak memiliki wewenang untuk membuka menu atau melakukan aksi tersebut. | Pastikan Anda menggunakan peran/akun yang sesuai, atau hubungi `SYSTEM_ADMIN` bila merasa seharusnya memiliki akses. |
| **`409 Conflict`** | Terjadi bentrok data (misalnya kode sudah dipakai, tanggal cuti tumpang tindih, atau periode payroll sudah dikunci). | Periksa kembali data yang sudah ada atau status periode saat ini sebelum mencoba lagi. |
| **`401 Unauthorized`** | Sesi login Anda sudah habis (*expired*) karena tidak aktif terlalu lama. | Anda akan diarahkan ke halaman **Login**; silakan masuk kembali. |
| **Timeout / Jaringan Putus** | Koneksi internet atau server terganggu saat memproses data. | Klik tombol **Coba Lagi** yang muncul. Sistem menggunakan pengaman *Idempotency-Key* sehingga klik ulang tidak akan membuat data ganda. |

---

## 7.3. Pertanyaan yang Sering Diajukan (FAQ)

**1. Mengapa saya tidak melihat tombol "Pilih Perusahaan" di header?**  
Pemilih perusahaan (*Company Switcher*) hanya muncul jika akun Anda memiliki akses ke **lebih dari 1 perusahaan**. Jika Anda hanya ditugaskan di 1 perusahaan, pemilih tersebut disembunyikan otomatis agar tampilan lebih sederhana.

**2. Mengapa menu tertentu tidak muncul di sidebar saya?**  
Daftar menu di sidebar menyesuaikan dengan modul yang diaktifkan oleh `SYSTEM_ADMIN` (*Module Toggle*). Jika suatu modul dinonaktifkan (misalnya mode *Payroll Only*), menu terkait tidak akan ditampilkan.

**3. Saya salah menekan tombol Hapus atau Reject, apakah bisa dibatalkan?**  
Untuk aksi penting seperti **Hapus**, **Reject**, **Minta Revisi**, **Lock Payroll**, dan **Publish Slip**, sistem selalu menampilkan **dialog konfirmasi** terlebih dahulu. Jika Anda sudah mengonfirmasi, hubungi `HR_ADMIN` atau `SYSTEM_ADMIN` sesuai jenis datanya untuk penanganan lebih lanjut.

**4. Mengapa muncul peringatan "Putar perangkat ke posisi Portrait" di HP saya?**  
Aplikasi HRMS dirancang optimal untuk tampilan tegak (*portrait*) pada ponsel agar tabel dan formulir mudah dibaca. Putar kembali ponsel Anda ke posisi tegak untuk melanjutkan.
