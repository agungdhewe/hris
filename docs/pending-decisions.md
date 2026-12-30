# Pending Decisions — Daftar Pembahasan Tim HRIS

> Dokumen ini menampung keputusan bisnis, kebijakan, dan aspek teknis yang ditunda untuk dibahas bersama tim.
> Item yang sudah disepakati dipindahkan ke [`GEMINI.md`](../GEMINI.md) atau [`docs/business-rules.md`](business-rules.md).
> **Prioritas pengembangan saat ini**: `hrms` (kerangka utama) → `ess` (pengurangan bottleneck input HR) → `openapi` (fase berikutnya).

---

## 1. Arsitektur & Keamanan yang Sudah Disepakati (Poin 1–2)

| ID | Topik | Keputusan Final | Status |
| :--- | :--- | :--- | :--- |
| P-01 | Topologi database `hrms` & `ess` (target 5.000 karyawan) | 1 cluster PostgreSQL 18 (pemisahan schema & DB user least-privilege), `hrms` sebagai *single source of truth*; mutasi/validasi kritikal dari `ess` melalui API internal `hrms`. | **Disepakati** (tercatat di `GEMINI.md`) |
| P-02 | Mekanisme autentikasi & sesi | Stateful session di Redis dengan cookie `HttpOnly` + `Secure` + `SameSite`, namespace & idle timeout terpisah `hrms`/`ess`, CSRF protection, Argon2id, rate limiting login, dan MFA wajib untuk role berprivilese tinggi (`HR Admin`, `Payroll Officer`, `System Admin`). | **Disepakati** (tercatat di `GEMINI.md`) |

---

## 2. Overlap, SLA, & Delegasi Approval (Poin 5)

Perlu dibahas dengan tim HR & operasional:
- **P-03 — Status pengajuan yang memblokir overlap**: Apakah hanya `PENDING` dan `APPROVED`, atau ada status lain (mis. `NEED_REVISION`)?
- **P-04 — Matriks kompatibilitas jenis izin**: Apakah izin **telat** dan izin **pulang cepat** boleh diajukan pada tanggal yang sama? Bagaimana kombinasinya dengan cuti setengah hari (jika ada)?
- **P-05 — Durasi SLA approval**: Berapa lama SLA untuk tiap jenis pengajuan (cuti, izin telat, pulang cepat, koreksi absensi)? Dihitung berdasarkan **hari kerja** atau **hari kalender**?
- **P-06 — Aksi saat SLA terlampaui**: Pengingat otomatis, eskalasi ke atasan di atasnya/HR, atau auto-approve/auto-reject?
- **P-07 — Batasan delegasi approval**: Apakah delegasi boleh lintas level/departemen, batas maksimal durasi delegasi, dan apa yang terjadi pada item `PENDING` saat masa delegasi berakhir?

---

## 3. Mutasi/SP Retroaktif & Exit Clearance (Poin 6)

Perlu dibahas dengan tim HR & Payroll:
- **P-08 — Mutasi/SP retroaktif di periode `LOCKED`**: Apakah ditolak total, diizinkan melalui prosedur `REOPEN` resmi, atau diproses sebagai penyesuaian/rapel pada periode berikutnya?
- **P-09 — Pengajuan `PENDING` saat mutasi atasan**: Tetap diproses atasan lama atau otomatis dialihkan ke atasan baru saat `effective_date` tercapai?
- **P-10 — Dampak SP aktif**: Apakah SP aktif otomatis memblokir promosi, bonus, mutasi, atau kenaikan gaji? Bagaimana masa berlaku dan skema level SP (SP1/SP2/SP3 atau lainnya)?
- **P-11 — Daftar wajib & sifat blokir Exit Clearance**: Unit/departemen mana saja yang menjadi checklist wajib? Apakah blokir finalisasi/pencairan final payroll bersifat **hard block mutlak**, atau bisa di-override oleh peran tertentu dengan alasan & audit wajib?
- **P-12 — Akses `ess` & slip gaji pasca exit**: Kapan akun `ess` dicabut (saat hari terakhir kerja atau setelah final payroll)? Apakah eks-karyawan tetap bisa mengunduh slip gaji historis, dan berapa lama?

---

## 4. Siklus & Aturan Payroll v1 (Poin 7)

Perlu dibahas dengan tim Finance & Payroll:
- **P-13 — Tanggal cutoff vs tanggal bayar**: Cutoff absensi/cuti/izin setiap tanggal berapa, dan tanggal pembayaran gaji setiap bulan?
- **P-14 — Formula prorata & pembulatan**: Metode prorata karyawan masuk/keluar di tengah periode (hari kalender vs hari kerja) dan aturan pembulatan nominal (`RoundingMode`).
- **P-15 — Komponen payroll & lembur v1**: Komponen tetap/tidak tetap, potongan wajib (pajak/BPJS), dan apakah perhitungan lembur masuk cakupan v1?
- **P-16 — Status rilis slip gaji ke `ess`**: Apakah slip gaji muncul otomatis saat payroll berstatus `CLOSED/PAID` atau memerlukan aksi publish terpisah oleh Payroll Officer?
- **P-17 — Kebijakan rapel/koreksi**: Mekanisme penyesuaian bila ditemukan selisih setelah periode sudah `LOCKED` atau `PAID`.

---

## 5. Keamanan Dokumen & `openapi` (Poin 8)

- **P-18 — Integrasi `openapi` (Ditunda ke fase berikutnya)**: Prioritas sistem eksternal, autentikasi partner (OAuth2/API key/mTLS), webhook signing, rate limit, dan dead-letter handling.
- **P-19 — Keamanan dokumen RustFS untuk `hrms`/`ess`** *(catatan: tetap relevan sejak fase awal `hrms`)*: TTL URL/proxy download dokumen sensitif (KTP, KK, foto profil, SP, slip gaji), batas ukuran/ekstensi upload, pemindaian malware/antivirus, serta kebutuhan enkripsi level kolom untuk NIK/rekening/gaji.

---

## 6. Detail Konfigurasi Absensi (Lanjutan Poin 4)

Arah umum sudah disepakati (semua parameter bisa dikonfigurasi lewat setting, dan tombol eksplisit **IN** / **OUT** untuk shift irregular/lintas hari). Nilai default awal yang perlu ditentukan saat implementasi `hrms`:
- **P-20 — Default toleransi & batas waktu**: Nilai default jendela clock-in sebelum shift, batas akhir clock-out setelah shift, toleransi telat/pulang cepat, dan batas waktu koreksi lupa tap.
