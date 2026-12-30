# Business Rules & QA Blueprint — HRIS

> Dokumen ini memuat ringkasan bisnis, batasan cakupan, daftar modul, template dokumentasi modul, kebijakan bisnis inti, dampak lintas sub-project, dan rencana skenario testing.
> Standar teknis, stack, keamanan, dan arsitektur berada di [`GEMINI.md`](../GEMINI.md).
> Keputusan yang ditunda untuk pembahasan tim dicatat di [`docs/pending-decisions.md`](pending-decisions.md).
> Setiap detail yang belum disepakati ditandai dengan `[TBD / PERLU DISKUSI]`.

---

## 1. Brief Sistem & Cakupan (v1 vs Fase Berikutnya)

### 1.1 Tujuan Sistem
Menyediakan platform HRIS terintegrasi yang terdiri dari 3 sub-project terpisah:
- **`hrms`**: pusat operasional HR, master data organisasi/karyawan, kebijakan & kalender, absensi/shift, cuti, karier/SP/mutasi, onboarding, exit clearance, kompensasi & benefit dasar, payroll, dan audit/versioning.
- **`ess`**: aplikasi mobile web (responsive) bagi karyawan dan atasan untuk layanan mandiri (pengajuan cuti/izin termasuk telat & pulang cepat, approval, delegasi approval, absensi, notifikasi/pengumuman, slip gaji, saldo cuti & rekap kehadiran).
- **`openapi`**: gateway integrasi eksternal yang terpisah dari `hrms` dan `ess`, namun menyepakati kontrak data/DTO/event bersama.

### 1.2 Batasan Cakupan v1 vs Fase Berikutnya

| Area | Cakupan v1 (Awal) | Fase Berikutnya `[TBD / PERLU DISKUSI]` |
| :--- | :--- | :--- |
| **Prioritas 1:** Inti HR (`hrms`) | Kerangka utama: master karyawan, dokumen sensitif (KTP, KK, foto profil, dll.), struktur organisasi dasar, onboarding checklist, karier, SP, mutasi, exit clearance, master kalender/kebijakan, absensi, shift, cuti, kompensasi & benefit dasar, payroll inti, audit log & versioning. | Rekrutmen/ATS, performance appraisal/OKR, LMS/training, succession planning, benefit fleksibel lanjutan, multi-negara/multi-mata uang. |
| **Prioritas 2:** Layanan Mandiri (`ess`) | Mendukung `hrms` agar input tidak bottleneck di tim HR: pengajuan cuti/izin (termasuk pulang cepat & telat), approval & delegasi approval, absensi (termasuk tombol eksplisit IN/OUT untuk shift irregular/lintas hari), saldo cuti & rekap kehadiran, slip gaji, notifikasi/pengumuman. | Klaim/reimbursement lanjutan, permintaan perubahan data pribadi self-service dengan approval berlapis `[TBD / PERLU DISKUSI]`, push notification native/PWA offline. |
| **Prioritas 3:** Integrasi Eksternal (`openapi`) | *Dikembangkan kemudian* — saat ini cukup menjaga pemisahan batas arsitektur & kontrak data dasar agar siap ditambahkan. | Gateway konektivitas eksternal ke `hrms` (mesin absensi, bank payroll, pajak/BPJS, ERP/akuntansi, IdP), webhook, marketplace connector. |

---

## 2. Daftar Modul per Sub-Project

### 2.1 `hrms`
1. `employee` — Manajemen karyawan (profil, status kerja, hubungan kerja, kontak darurat, dokumen sensitif di RustFS).
2. `onboarding` — Onboarding checklist karyawan baru (tugas pra-masuk, verifikasi dokumen, penugasan aset/akses).
3. `master-policy` — Master kalender kerja, hari libur, kebijakan perusahaan, aturan cuti, aturan absensi/toleransi, parameter payroll.
4. `shift` — Definisi shift (termasuk shift lintas hari), jadwal kerja, penugasan shift & rotasi.
5. `attendance` — Data absensi mentah & hasil rekonsiliasi (clock-in/out, keterlambatan, pulang cepat, lembur `[TBD / PERLU DISKUSI]`, koreksi absensi).
6. `leave` — Manajemen cuti & izin, saldo/kuota cuti, accrual, carry-forward/expire `[TBD / PERLU DISKUSI]`.
7. `career` — Riwayat karier, promosi, demosi, perubahan status kepegawaian.
8. `mutation` — Mutasi unit/lokasi/jabatan/atasan dengan tanggal efektif.
9. `disciplinary` — Surat Peringatan (SP1/SP2/SP3 atau skema perusahaan `[TBD / PERLU DISKUSI]`), masa berlaku, dan dampaknya.
10. `exit-clearance` — Proses resign/terminasi, checklist clearance lintas departemen, pemblokiran penyelesaian/final payroll jika belum clear.
11. `compensation-benefit` — Kompensasi & benefit dasar (gaji pokok, tunjangan tetap/tidak tetap, potongan dasar).
12. `payroll` — Siklus payroll, kalkulasi, lock period, idempotency eksekusi, finalisasi, penerbitan slip gaji, penyesuaian/rapel `[TBD / PERLU DISKUSI]`.
13. `audit-versioning` — Audit log perubahan sensitif & riwayat versi data master/transaksi/kebijakan.

### 2.2 `ess`
1. `leave-permission` — Pengajuan cuti & izin (termasuk izin telat & pulang cepat), lampiran, pembatalan/penarikan pengajuan.
2. `approval` — Daftar & aksi approval (approve/reject/request revision `[TBD / PERLU DISKUSI]`), tracking SLA & riwayat.
3. `approval-delegation` — Pengaturan delegasi approval sementara (periode aktif, cakupan tipe pengajuan, pembatalan).
4. `attendance` — Absensi mandiri (clock-in/out, validasi lokasi/selfie/perangkat `[TBD / PERLU DISKUSI]`) dan riwayat harian.
5. `leave-balance-summary` — Informasi saldo cuti & rekap kehadiran karyawan.
6. `payslip` — Akses lihat/unduh slip gaji periode terpublikasi (dengan proteksi akses dokumen).
7. `notification-announcement` — Notifikasi transaksi (status pengajuan, pengingat SLA, delegasi) & pengumuman perusahaan.

### 2.3 `openapi`
> Catatan path: saat ini direktori `docs/hrms/{modules,qa}` dan `docs/ess/{modules,qa}` sudah tersedia; untuk `openapi` diusulkan mengikuti pola yang sama di `docs/openapi/{modules,qa}` `[TBD / PERLU DISKUSI]`.

1. `integration-gateway` — Autentikasi client eksternal, routing versi API, rate limit, dan logging integrasi.
2. `data-contracts` — Spesifikasi kontrak data/DTO/event bersama yang disepakati dengan `hrms` & `ess`.
3. `inbound-webhook` — Penerimaan event/callback dari sistem eksternal (dengan idempotency & signature verification).
4. `outbound-sync` — Pengiriman event/data ke sistem eksternal (retry policy, dead-letter handling `[TBD / PERLU DISKUSI]`).

---

## 3. Template Standar Dokumen per Modul

Setiap modul di atas wajib memiliki **1 dokumen spesifikasi modul** dan **1 dokumen skenario QA** yang terpisah mengikuti pola folder yang sudah ada:
- Spesifikasi modul: `docs/<sub-project>/modules/<kode-modul>.md`
- Skenario QA modul: `docs/<sub-project>/qa/<kode-modul>-test.md`

### Template Wajib `docs/<sub-project>/modules/<kode-modul>.md`

```markdown
# Modul: <Nama Modul> (`<sub-project>/<kode-modul>`)

- **Status**: Draft / Review / Disepakati
- **Versi Cakupan**: v1 / Fase Berikutnya
- **Pemilik Bisnis**: [TBD / PERLU DISKUSI]
- **Tanggal Pembaruan**: YYYY-MM-DD

## 1. Tujuan & Ruang Lingkup
- Tujuan bisnis modul.
- Yang termasuk (in-scope) dan tidak termasuk (out-of-scope) pada v1.

## 2. Aktor, Peran & Hak Akses (RBAC)
- Matriks peran (mis. Karyawan, Atasan Langsung, Delegasi, HR Admin, Payroll Officer, Auditor, API Client).
- Batasan cakupan data (own data / direct reports / unit / seluruh perusahaan).

## 3. Aturan Bisnis & Validasi
- Aturan bernomor (BR-01, BR-02, ...) yang dapat dirujuk langsung oleh QA dan developer.
- Validasi wajib, state machine/transisi status, serta pengecualian resmi.
- Item belum final ditandai `[TBD / PERLU DISKUSI]`.

## 4. Data Utama, Dokumen & Audit
- Entitas bisnis utama & field sensitif/PII.
- Dokumen terkait (disimpan di RustFS, jika ada) & aturan retensi.
- Aksi yang wajib masuk audit log / versioning.

## 5. Idempotency, Lock Period & Konkurensi
- Operasi yang wajib idempotent dan kunci keunikannya.
- Dampak bila periode berstatus LOCKED/CLOSED.

## 6. Dampak Lintas Sub-Project & Kontrak Data
- Interaksi dengan modul lain di `hrms`, `ess`, dan/atau kontrak DTO/event `openapi`.
- Event yang diproduksi/dikonsumsi.

## 7. Pertanyaan Terbuka
- Daftar `[TBD / PERLU DISKUSI]` khusus modul ini.
```

---

## 4. Kebijakan Bisnis Inti & Dampak Lintas Sub-Project

### 4.1 Absensi & Shift Lintas Hari
- **Definisi**: Shift yang waktu mulainya pada hari H dan waktu selesainya melewati pukul 00:00 pada hari H+1 (contoh: 22:00–06:00).
- **Aturan inti**:
  - Setiap catatan kehadiran wajib terikat pada **tanggal kerja shift** (tanggal mulai shift / *shift work date*), bukan semata tanggal kalender timestamp clock-out.
  - **Konfigurasi kebijakan**: toleransi telat, toleransi pulang cepat, jendela clock-in sebelum shift dimulai, batas akhir clock-out setelah shift berakhir, serta aturan lupa tap (tidak clock-in atau tidak clock-out) **wajib dapat diatur melalui menu setting & konfigurasi** (`master-policy`), bukan di-hardcode (nilai default awal: lihat [`docs/pending-decisions.md`](pending-decisions.md) P-20).
  - **Tombol eksplisit IN / OUT untuk shift irregular & lintas hari**: pada antarmuka absensi (`ess`), jika shift karyawan bersifat **irregular** atau **lintas hari**, sistem wajib menyediakan **tombol eksplisit `IN` dan `OUT`** — dilarang langsung melakukan auto-absen/auto-toggle tanpa pilihan eksplisit pengguna untuk mencegah salah pencatatan masuk/pulang di pergantian hari.
  - Pengajuan izin telat/pulang cepat/cuti pada shift lintas hari dihitung terhadap jadwal shift aktif dan kalender hari libur yang berlaku.
  - Kebijakan *grace period*, aturan perpindahan DST/multi-zona waktu (jika ada), dan aturan kerja di hari libur `[TBD / PERLU DISKUSI]`.
- **Dampak lintas sub-project**:
  - `hrms` (`shift`, `attendance`, `master-policy`, `payroll`) menentukan jadwal efektif, perhitungan menit telat/pulang cepat, dan dampaknya ke payroll.
  - `ess` (`attendance`, `leave-permission`, `leave-balance-summary`) wajib menampilkan shift kerja yang benar pada pergantian tanggal dan menghitung durasi izin/cuti secara konsisten dengan `hrms`.
  - `openapi` (bila menerima log dari mesin absensi eksternal) harus mengirim timestamp beserta zona waktu/UTC dan device identifier agar pencocokan shift tidak meleset.

### 4.2 Overlap Pengajuan & SLA Approval
- **Aturan overlap**:
  - Sistem wajib mencegah pengajuan ganda/tumpang tindih (overlap) untuk karyawan yang sama pada rentang tanggal/jam yang beririsan untuk jenis pengajuan yang saling bertentangan (mis. dua cuti di hari yang sama, atau cuti penuh bertabrakan dengan izin telat/pulang cepat).
  - Status pengajuan mana saja yang dihitung sebagai "aktif memblokir overlap" (mis. `PENDING`, `APPROVED`, sedangkan `REJECTED`/`CANCELLED` tidak memblokir) `[TBD / PERLU DISKUSI]`.
  - Matriks kompatibilitas antar jenis izin (mis. apakah izin telat dan izin pulang cepat boleh di tanggal yang sama) `[TBD / PERLU DISKUSI]`.
- **Aturan SLA Approval**:
  - Setiap tipe pengajuan memiliki target waktu approval (SLA) yang terkonfigurasi di `master-policy` (`[TBD / PERLU DISKUSI]`: durasi SLA per jenis, perhitungan hari kerja vs hari kalender).
  - Mekanisme saat SLA terlampaui: pengingat otomatis, eskalasi ke atasan lebih tinggi/HR, atau auto-approve/auto-reject `[TBD / PERLU DISKUSI]`.
  - **Delegasi approval**: delegasi hanya berlaku pada rentang tanggal aktif dan tipe pengajuan yang didelegasikan; aksi yang dilakukan oleh delegasi wajib menyimpan identitas **approver aktual** sekaligus **pemberi delegasi** untuk jejak audit.
  - Pencegahan *self-approval* dan *circular delegation* (`A → B → A`) wajib ditegakkan.
- **Dampak lintas sub-project**:
  - `ess` (`leave-permission`, `approval`, `approval-delegation`, `notification-announcement`) menjalankan interaksi pengajuan, approval, delegasi, dan notifikasi SLA.
  - `hrms` (`master-policy`, `leave`, `attendance`, `audit-versioning`) menjadi sumber aturan SLA, validasi overlap final, saldo cuti, dan pencatatan audit.
  - `openapi` (jika meneruskan notifikasi/approval dari channel eksternal) wajib mematuhi kontrak status, SLA, dan idempotency approval.

### 4.3 Tanggal Efektif Mutasi & Surat Peringatan (SP)
- **Aturan inti**:
  - Setiap perubahan mutasi (unit, jabatan, lokasi, atasan, komponen gaji) dan SP memiliki `effective_date` eksplisit yang dapat bersifat **berlaku sekarang**, **masa depan (scheduled)**, atau **berlaku mundur (retroaktif)**.
  - Perubahan yang dijadwalkan di masa depan tidak boleh memengaruhi transaksi aktif sebelum `effective_date` tercapai.
  - Perubahan **retroaktif** pada rentang tanggal yang berada di dalam periode `LOCKED`/`CLOSED` **wajib ditolak**, kecuali melalui prosedur khusus (reopen resmi atau penyesuaian pada periode berikutnya/rapel `[TBD / PERLU DISKUSI]`).
  - Efek SP terhadap kelayakan promosi, bonus, mutasi, atau komponen kompensasi lainnya selama masa berlaku SP `[TBD / PERLU DISKUSI]`.
  - Jika mutasi mengubah atasan langsung, mekanisme perpindahan pengajuan yang masih berstatus `PENDING` (tetap di atasan lama atau pindah ke atasan baru) `[TBD / PERLU DISKUSI]`.
- **Dampak lintas sub-project**:
  - `hrms` (`career`, `mutation`, `disciplinary`, `compensation-benefit`, `payroll`, `audit-versioning`) menjaga histori versi data berdasarkan `effective_date`.
  - `ess` (`approval`, `notification-announcement`, `leave-permission`) wajib memakai struktur atasan yang efektif saat routing approval dan menampilkan status terbaru kepada karyawan.
  - `openapi` yang menyinkronkan struktur organisasi/master karyawan wajib menggunakan `effective_date` dalam kontrak DTO/event agar tidak menimpa histori.

### 4.4 Blokir Exit Clearance
- **Aturan inti**:
  - Karyawan dalam proses offboarding wajib menyelesaikan seluruh item **exit clearance** dari unit terkait (mis. aset IT, HR, keuangan/pinjaman, atasan langsung — daftar final unit & item `[TBD / PERLU DISKUSI]`).
  - Selama masih ada item clearance wajib yang berstatus belum selesai (`OPEN`/`PENDING`/`REJECTED`), sistem **memblokir** penutupan status offboarding dan/atau finalisasi/pencairan final payroll (`[TBD / PERLU DISKUSI]`: apakah blokir bersifat hard block mutlak atau bisa di-override oleh peran tertentu dengan alasan & audit wajib).
  - Status karyawan saat exit (kapan akses `ess` dicabut, apakah slip gaji historis tetap dapat diakses setelah terminasi dan untuk berapa lama) `[TBD / PERLU DISKUSI]`.
- **Dampak lintas sub-project**:
  - `hrms` (`exit-clearance`, `employee`, `payroll`, `audit-versioning`) menegakkan status clearance dan syarat final payroll.
  - `ess` (`payslip`, `leave-permission`, `approval`, `approval-delegation`) wajib mematikan pengajuan baru dan menangani pencabutan akses/pengalihan approval pending saat karyawan keluar.
  - `openapi` dapat menerima/mengirim event status exit untuk menonaktifkan akun di sistem eksternal terkait `[TBD / PERLU DISKUSI]`.

### 4.5 Lock Period & Idempotency Payroll
- **Lock Period**:
  - Siklus payroll mengikuti tahapan status eksplisit (contoh: `OPEN` → `CUT_OFF` → `LOCKED` → `PAID/CLOSED`, dengan transisi resmi `[TBD / PERLU DISKUSI]`).
  - Saat periode berstatus `LOCKED`/`CLOSED`, seluruh data sumber yang memengaruhi kalkulasi periode tersebut (absensi, izin/cuti, shift, lembur, komponen kompensasi, mutasi efektif dalam periode) **dikunci** dan tidak dapat dimutasi tanpa prosedur `REOPEN` resmi yang berotorisasi khusus dan tercatat lengkap di audit log.
  - Definisi periode cutoff absensi vs tanggal bayar payroll serta kebijakan koreksi retroaktif/rapel `[TBD / PERLU DISKUSI]`.
- **Idempotency Payroll**:
  - Proses generate/hitung ulang payroll, approval/lock, finalisasi/posting, dan penerbitan slip gaji wajib bersifat **idempotent** per kombinasi `(entitas/perusahaan, periode, jenis run/batch)` sehingga klik ganda atau retry sistem tidak pernah menghasilkan duplikasi transaksi gaji, duplikasi slip, atau duplikasi potongan.
  - Slip gaji yang dipublikasikan ke `ess` hanya boleh berasal dari payroll run berstatus final/published (`[TBD / PERLU DISKUSI]`: status tepat yang mengizinkan rilis slip).
- **Dampak lintas sub-project**:
  - `hrms` (`payroll`, `attendance`, `leave`, `compensation-benefit`, `mutation`, `exit-clearance`, `audit-versioning`) menjadi otoritas tunggal status periode dan kalkulasi payroll.
  - `ess` (`payslip`, `leave-permission`, `attendance`) menolak pengajuan/koreksi pada periode terkunci dan hanya menampilkan slip gaji yang sudah dirilis.
  - `openapi` (mis. integrasi bank/ERP/akuntansi) wajib membawa idempotency key per batch payroll agar pengiriman ulang tidak menyebabkan transfer atau jurnal ganda.

---

## 5. Rencana & Skenario Testing per Modul (QA)

Setiap modul wajib memiliki file `docs/<sub-project>/qa/<kode-modul>-test.md` dengan 4 kategori wajib: **Positif**, **Negatif**, **Edge Case**, dan **Peran/RBAC**. Berikut baseline skenario inti per modul:

### 5.1 Modul `hrms`

| Modul | Positif | Negatif | Edge Case | Peran / RBAC |
| :--- | :--- | :--- | :--- | :--- |
| `employee` | Tambah/ubah karyawan + unggah dokumen KTP/KK/foto ke RustFS dengan valid. | NIK/email duplikat, file melebihi batas atau tipe tidak diizinkan. | Update data di tanggal efektif transisi; dokumen sensitif diakses lewat URL kedaluwarsa. | HR Admin dapat kelola sesuai cakupan; role non-HR ditolak akses dokumen sensitif karyawan lain. |
| `onboarding` | Buat checklist onboarding & selesaikan semua item wajib. | Tandai selesai saat item wajib belum lengkap. | Karyawan batal bergabung sebelum tanggal masuk; perubahan template saat checklist berjalan. | HR/unit terkait hanya dapat update item tanggung jawabnya. |
| `master-policy` | Simpan kalender libur & kebijakan baru dengan tanggal efektif. | Rentang tanggal kebijakan tumpang tindih tidak valid / nilai negatif. | Perubahan kebijakan di tengah periode aktif atau periode `LOCKED`. | Hanya admin kebijakan yang dapat ubah; audit mencatat before/after. |
| `shift` | Buat shift reguler & lintas hari (22:00–06:00) dan assign ke karyawan. | Jam selesai invalid atau assignment ganda di tanggal sama. | Shift melintasi pergantian bulan/tahun/hari libur nasional. | Hanya HR/scheduler yang dapat mengubah jadwal; karyawan hanya baca. |
| `attendance` | Rekam & rekonsiliasi absensi shift reguler & lintas hari. | Clock-out sebelum clock-in; koreksi pada periode `LOCKED`. | Lupa clock-out; multi-tap dalam hitungan detik (idempotency); izin telat/pulang cepat parsial. | HR dapat koreksi sesuai alasan wajib; karyawan tidak dapat koreksi langsung tanpa alur izin. |
| `leave` | Alokasi kuota, pemotongan saldo saat cuti disetujui, pengembalian saat batal resmi. | Pengajuan melebihi saldo; tanggal overlap dengan cuti aktif. | Cuti melintasi tahun/periode expire saldo; approval bersamaan (race condition saldo). | Hanya approver/HR berwenang yang dapat override/adjust saldo (dengan audit). |
| `career` | Catat promosi/demosi/perubahan status kerja & riwayat tampil kronologis. | Tanggal efektif sebelum tanggal bergabung. | Dua perubahan karier pada tanggal efektif yang sama. | Hanya HR berwenang dapat mengubah; riwayat lama tidak dapat dihapus. |
| `mutation` | Mutasi unit/lokasi/atasan dengan tanggal efektif masa depan. | Mutasi retroaktif pada periode `LOCKED`. | Mutasi saat karyawan masih memiliki approval `PENDING` sebagai pemohon atau atasan. | Hanya HR berwenang; akses data karyawan lama/baru mengikuti cakupan unit pasca efektif. |
| `disciplinary` | Terbitkan SP dengan masa berlaku & lampiran dokumen privat. | SP dengan tanggal selesai sebelum tanggal mulai / tanpa alasan. | SP aktif saat karyawan diajukan promosi/mutasi; SP kedaluwarsa otomatis tidak lagi aktif. | Hanya HR/pejabat berwenang yang dapat melihat isi & dokumen SP. |
| `exit-clearance` | Buat exit clearance, lengkapi semua item departemen, tutup proses. | Tutup exit / final payroll saat masih ada item wajib belum clear. | Karyawan membatalkan resign; item clearance ditolak lalu diajukan ulang. | Departemen terkait hanya dapat menutup item miliknya; blokir override tanpa hak khusus. |
| `compensation-benefit` | Atur gaji pokok & tunjangan/potongan dasar dengan tanggal efektif. | Nominal negatif / skala desimal tidak valid. | Perubahan gaji di tengah periode payroll (prorata `[TBD / PERLU DISKUSI]`). | Data kompensasi hanya dapat diakses Payroll/HR tertentu; diblokir untuk role umum. |
| `payroll` | Generate payroll, lock period, finalisasi, terbitkan slip gaji. | Edit absensi/komponen saat periode `LOCKED`; jalankan generate dua kali tanpa beda batch. | Retry request saat timeout (idempotency); karyawan exit belum clear; pembulatan `BigDecimal`. | Hanya Payroll Officer dapat run/lock; reopen butuh otorisasi khusus + audit wajib. |
| `audit-versioning` | Setiap aksi kritikal tercatat lengkap (aktor, timestamp UTC, diff termasking). | Upaya ubah/hapus audit log ditolak. | Aksi oleh delegasi approval menyimpan aktor aktual + pemberi delegasi. | Auditor hanya baca; secret/PII sensitif tidak bocor di log. |

### 5.2 Modul `ess`

| Modul | Positif | Negatif | Edge Case | Peran / RBAC |
| :--- | :--- | :--- | :--- | :--- |
| `leave-permission` | Ajukan cuti, izin telat, dan pulang cepat + lampiran valid. | Pengajuan overlap, saldo kurang, atau tanggal di periode `LOCKED`. | Submit ganda akibat koneksi lambat (idempotency); pengajuan pada shift lintas hari. | Karyawan hanya dapat mengajukan/membatalkan pengajuan miliknya sendiri. |
| `approval` | Atasan menyetujui/menolak pengajuan sesuai SLA. | Approve pengajuan yang sudah diputuskan / milik bawahan orang lain. | SLA terlampaui saat approver cuti; dua approver/delegasi menekan approve bersamaan. | Cegah self-approval; hanya atasan langsung atau delegasi aktif yang berhak. |
| `approval-delegation` | Atur delegasi approval untuk rentang tanggal & tipe tertentu. | Delegasi ke diri sendiri atau rentang tanggal tidak valid. | *Circular delegation* (`A → B → A`); delegasi berakhir saat masih ada item pending. | Hanya pemegang wewenang approval (atau admin berwenang) yang dapat mengatur delegasi. |
| `attendance` | Clock-in/out dari mobile web responsive & lihat status hari ini. | Clock-in di luar ketentuan/perangkat tidak valid `[TBD / PERLU DISKUSI]`. | Shift lintas hari melewati tengah malam; request ganda saat jaringan tidak stabil. | Karyawan hanya dapat melihat & mencatat absensi miliknya sendiri. |
| `leave-balance-summary` | Tampilkan saldo cuti & rekap kehadiran akurat sesuai `hrms`. | Manipulasi parameter `employeeId` untuk mengintip karyawan lain. | Tampilan saat pergantian periode/cutoff atau setelah pembatalan cuti. | Data scoped ketat ke akun login (IDOR protection). |
| `payslip` | Lihat & unduh slip gaji periode yang sudah dirilis. | Akses slip gaji draft/belum rilis atau milik karyawan lain. | Akses slip pasca tanggal exit (`[TBD / PERLU DISKUSI]`); link unduhan kedaluwarsa. | Hanya pemilik slip (atau role berwenang sesuai kebijakan) yang dapat mengunduh. |
| `notification-announcement` | Terima notifikasi status pengajuan, pengingat SLA, dan pengumuman. | Akses pengumuman yang bukan target unit/perannya. | Notifikasi duplikat saat retry event; status dibaca lintas perangkat. | Target penerima sesuai peran/unit; tidak membocorkan detail sensitif di notifikasi umum. |

### 5.3 Modul `openapi`

| Modul | Positif | Negatif | Edge Case | Peran / RBAC |
| :--- | :--- | :--- | :--- | :--- |
| `integration-gateway` | Request eksternal terautentikasi dengan versi API valid berhasil. | API key/token invalid, expired, atau melebihi rate limit. | Versi API deprecated; panggilan langsung dari `hrms`/`ess` dilarang secara arsitektur. | Scope client dibatasi per resource/endpoint (least privilege). |
| `data-contracts` | Payload sesuai skema DTO/event berversi diterima & diproses. | Field wajib hilang, format tanggal/zona waktu salah. | Backward compatibility saat penambahan field opsional versi minor. | Hanya kontrak terotorisasi yang dapat diakses tiap partner client. |
| `inbound-webhook` | Webhook dengan signature valid & idempotency key baru diproses. | Signature invalid atau payload tidak cocok dengan hash idempotency key sama. | Webhook datang berulang/tidak berurutan (*out-of-order*). | Client hanya boleh mengirim webhook ke topik/endpoint yang terdaftar. |
| `outbound-sync` | Event perubahan terkirim ke sistem eksternal dan tercatat ack. | Target eksternal error/timeout ditangani sesuai retry policy. | Duplikasi pengiriman dicegah dengan idempotency key; pemrosesan dead-letter `[TBD / PERLU DISKUSI]`. | Kredensial tujuan terisolasi via secret manager; tidak dicatat ke log. |

---

## 6. Pertanyaan Klarifikasi Paling Krusial

Seluruh daftar pertanyaan terbuka yang ditunda untuk dibahas bersama tim kini dikelola terpusat di **[`docs/pending-decisions.md`](pending-decisions.md)** (keputusan arsitektur DB `P-01` & autentikasi `P-02` sudah disepakati; item terbuka `P-03` s.d. `P-20`):
- Overlap, SLA, & delegasi approval (`P-03` s.d. `P-07`).
- Mutasi/SP retroaktif & exit clearance (`P-08` s.d. `P-12`).
- Siklus & aturan payroll v1 (`P-13` s.d. `P-17`).
- Integrasi `openapi` fase berikutnya & keamanan dokumen RustFS (`P-18`, `P-19`).
- Nilai default konfigurasi toleransi & lupa tap absensi (`P-20`).
