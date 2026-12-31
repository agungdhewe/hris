# Bab 1: Memulai & Navigasi Dasar

Bab ini menjelaskan cara masuk ke aplikasi HRMS, mengamankan akun Anda, serta memahami tata letak layar di desktop maupun perangkat mobile.

---

## 1.1. Login ke Aplikasi

1. Buka browser Anda dan akses alamat aplikasi HRMS (contoh pada lingkungan lokal: `http://localhost:8080/login`).
2. Masukkan **Username atau Email** Anda.
3. Masukkan **Password** Anda.
4. *(Opsional)* Centang **Ingat saya** (*Remember Me*) jika Anda menggunakan perangkat pribadi.
5. Klik tombol **Masuk**.

![Halaman Login HRMS](images/01-login.png)

> [!NOTE]
> Fitur **Ingat saya** hanya menyimpan informasi username/identitas masuk Anda secara lokal agar lebih praktis saat login berikutnya—sistem **tidak pernah** menyimpan password Anda dalam bentuk teks biasa.

> [!TIP]
> Jika Anda menggunakan lingkungan uji lokal/pengembangan (`local`/`dev`), Anda dapat menggunakan akun uji yang tersedia pada dokumentasi internal tim. **Jangan pernah** menggunakan password uji tersebut di lingkungan produksi.

---

## 1.2. Lupa & Reset Password

Jika Anda lupa password:
1. Pada halaman Login, klik tautan **Lupa Password?**.
2. Masukkan **Email** atau **Username** yang terdaftar, lalu kirim permintaan reset.
3. Buka tautan reset password yang dikirimkan ke email Anda.
4. Masukkan **Password Baru** dan **Konfirmasi Password** (keduanya harus sama persis).
5. Simpan perubahan, lalu login kembali menggunakan password baru Anda.

> [!WARNING]
> Untuk peran berprivilese tinggi (`SYSTEM_ADMIN`, `HR_ADMIN`, `PAYROLL_OFFICER`), panjang password minimal adalah **12 karakter**. Untuk peran lainnya, minimal **8 karakter**.

---

## 1.3. Aktivasi MFA (Multi-Factor Authentication)

Untuk keamanan tambahan, peran tertentu (`SYSTEM_ADMIN`, `HR_ADMIN`, `PAYROLL_OFFICER`) diwajibkan mengaktifkan MFA pada lingkungan *staging* dan *production*:
1. Setelah login, jika MFA belum aktif dan diwajibkan, sistem akan mengarahkan Anda ke halaman aktivasi MFA (atau Anda dapat membukanya melalui menu **Profil Saya**).
2. Pindai **QR Code** yang tampil menggunakan aplikasi autentikator di ponsel Anda (seperti Google Authenticator atau Microsoft Authenticator).
3. Masukkan **6 digit kode OTP** yang muncul di aplikasi autentikator Anda.
4. Klik **Konfirmasi / Aktifkan MFA**.

---

## 1.4. Navigasi Header & Company Switcher

Pada tampilan desktop (`>= 768px`), bagian atas layar (*Header*) menampilkan:
- **Judul Aplikasi & Versi** (sebelah kiri/tengah atas).
- **Nama Perusahaan Aktif (*Company Switcher*)**: jika akun Anda memiliki akses ke lebih dari satu perusahaan, Anda dapat mengklik nama perusahaan tersebut untuk memilih perusahaan lain melalui kotak pencarian (*searchable combobox*). Saat perusahaan diganti, data di halaman akan otomatis diperbarui.
- **Identitas Pengguna (Pojok Kanan/Kiri Atas)**: menampilkan nama Anda; klik bagian ini untuk membuka halaman **Profil Saya**.

---

## 1.5. Sidebar Sticky (Menu Samping)

Menu samping (*Sidebar*) di sebelah kiri terbagi menjadi **3 zona tetap**:
1. **Zona Atas (Sticky)**:
   - **Cari menu...**: ketik nama menu untuk menyaring daftar menu secara langsung. Tekan `Esc` untuk menghapus pencarian.
   - **Dashboard**: selalu tampil tepat di bawah kotak pencarian sebagai halaman utama.
2. **Zona Tengah (Dapat digulir)**: berisi daftar grup menu sesuai modul yang aktif dan hak akses Anda.
3. **Zona Bawah (Sticky)**: tombol **Keluar / Logout** untuk mengakhiri sesi dengan aman.

---

## 1.6. Tampilan Mobile (Portrait & Landscape)

- **Mobile Portrait (`< 768px`)**: header menjadi lebih ringkas (ikon menu `≡`, ikon profil, dan nama perusahaan). Ketuk ikon `≡` untuk membuka atau menutup sidebar menu.
- **Mobile Landscape**: jika Anda memutar ponsel ke posisi mendatar (*landscape*) pada layar kecil, sistem akan menampilkan layar peringatan agar Anda memutar kembali perangkat ke posisi tegak (*portrait*) demi kenyamanan membaca tabel dan formulir.

![Tampilan Mobile Portrait HRMS](images/04-mobile-portrait.png)

---

## 1.7. Halaman Profil Saya

Untuk membuka **Profil Saya**, klik nama/ikon pengguna Anda di bagian header:
1. **Ringkasan Akun**: melihat nama lengkap, username, email, peran aktif, dan status MFA.
2. **Foto Profil**: unggah foto profil baru (maksimal **2 MB**, format JPEG/PNG/WebP).
3. **Mode Gelap / Terang (*Dark / Light Mode*)**: klik tombol pengubah tema di bagian *Preferensi Tampilan & Sesi* untuk beralih antara mode gelap dan mode terang.
4. **Ganti Password**: ubah password lama Anda dengan password baru dan konfirmasi password.
5. **Pengaturan MFA**: aktifkan atau kelola autentikasi dua faktor (TOTP).
6. **Keluar / Logout**: tombol untuk keluar dari aplikasi.

![Halaman Profil Saya HRMS](images/03-profil-saya.png)
