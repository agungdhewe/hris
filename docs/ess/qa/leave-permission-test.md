# QA Test Scenarios: `ess/leave-permission`

- **Modul Acuan**: [`docs/ess/modules/leave-permission.md`](../modules/leave-permission.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ELP-P01** | `BR-ELP-01`, `BR-ELP-03` | Ajukan cuti penuh, ½ hari, telat, & pulang cepat | Pilih `leave_type` dari `hrms` → isi form → submit dengan lampiran PDF valid. | Berhasil (`201`), toast `top-center`, draft lokal terhapus, status `PENDING` tampil di *card list*. |
| **TC-ELP-P02** | `BR-ELP-02` | Simpan & buang draft lokal | Isi form cuti → simpan sebagai draft → buka lagi → buang. | Draft tersimpan di `ess_draft_request` tanpa memblokir overlap & dapat di-`HARD_DELETE`. |
| **TC-ELP-P03** | `BR-ELP-04` | Perbaiki & submit ulang `NEED_REVISION` | Buka pengajuan `NEED_REVISION` → baca alasan atasan → edit & submit. | Status kembali `PENDING` dan catatan histori tetap utuh. |
| **TC-ELP-P04** | `BR-ELP-05` | Multi-*employment* switcher (*Group*) | Karyawan punya `employment` PT A & PT B → ganti PT di switcher. | Daftar pengajuan, `leave_type`, dan saldo otomatis berpindah ke PT yang dipilih. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ELP-N01** | `BR-ELP-01` | Submit overlap / saldo kurang / periode `LOCKED` | Ajukan tanggal bentrok atau bulan terkunci. | Pesan error jelas dari `hrms` ditampilkan; form **tidak tertutup**. |
| **TC-ELP-N02** | `BR-ELP-03` | Lampiran > 5 MB atau ekstensi palsu | Upload file tidak valid. | Ditolak `400 Bad Request` dengan validasi inline. |
| **TC-ELP-N03** | §2 | Pengajuan oleh akun *read-only* pasca exit | Eks-karyawan (mode 90 hari) coba buka form/submit cuti. | Ditolak `403 Forbidden`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ELP-E01** | §5 | Koneksi putus / double-tap Submit | Klik Submit 2× saat sinyal lemah → tekan **Coba Lagi**. | Tombol *disabled* (`cursor: wait`) saat proses; `Idempotency-Key` memastikan hanya 1 pengajuan tercipta di `hrms`. |
| **TC-ELP-E02** | `BR-ELP-05` | Responsif layar `< 768px` & `Esc` *Modal Stack* | Buka form sebagai *full-screen dialog* → tekan `Esc` saat form *dirty*. | Target sentuh `>= 44×44 px`; `Esc` memicu konfirmasi *"Buang perubahan?"*. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ELP-R01** | §2 | Akses/batalkan pengajuan karyawan lain (IDOR) | Manipulasi `requestId`/`employmentId` pada URL/payload. | Ditolak `403 Forbidden` oleh API internal `hrms`. |
| **TC-ELP-R02** | `C-01` | Verifikasi session timeout `401` | Session Redis habis/dicabut saat user sedang isi form → tekan Submit. | Helper `fetch()` otomatis redirect ke `/login`. |
| **TC-ELP-R03** | `BR-MP-05` | Menu disembunyikan saat *feature toggle* off | Mode *Payroll Only*. | Menu tidak tampil di shell & endpoint ditolak `403`/`404`. |
