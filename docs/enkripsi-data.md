# Panduan Step-by-Step Enkripsi Data PII (`hrms`)

> Dokumen ini adalah panduan teknis & operasional untuk fitur **enkripsi level kolom (Field-Level Encryption)** yang disepakati pada **`P-19`** ([`docs/pending-decisions.md`](pending-decisions.md)).
> Target kolom awal: **`NIK`**, **`NPWP`**, dan **`nomor rekening bank`**.

---

## 1. Prinsip Utama
1. **Konfigurasi dilakukan saat *runtime*** (environment variable / Secret Manager / KMS), **bukan saat build**. Satu binary/image yang sama dipakai di semua environment & klien.
2. **Master key tidak pernah disimpan di database atau Git.**
3. **Jika kunci hilang tanpa backup, data terenkripsi permanen tidak dapat dibaca.** Backup kunci terpisah wajib dilakukan sebelum mengaktifkan di produksi.
4. **Hard security floor tetap wajib** meskipun fitur enkripsi kolom dimatikan: TLS, enkripsi disk PostgreSQL, RBAC/*data scoping*, masking PII di UI/log, dan audit log.

---

## 2. Siapkan Kolom Database (Flyway)

Untuk setiap field sensitif yang mendukung enkripsi opsional, siapkan struktur berikut sejak awal:
- `<field>_value` (`TEXT`): menyimpan plaintext (bila enkripsi nonaktif) **atau** Base64 ciphertext `AES-256-GCM` format `v<versi>:<iv>:<ciphertext+tag>`.
- `<field>_key_version` (`VARCHAR(16)` NULL): `NULL` bila plaintext; mis. `v1`, `v2` bila terenkripsi.
- `<field>_blind_index` (`CHAR(64)` NULL, terindeks): hash **HMAC-SHA256** (memakai kunci terpisah) dari nilai yang sudah dinormalisasi (mis. trim & hapus spasi/strip) untuk kebutuhan **cek duplikat / pencarian exact-match** tanpa mendekripsi seluruh tabel.

---

## 3. Siapkan Environment Variable (*Runtime*)

> Di lokal (`dev`) boleh menggunakan file `.env` yang wajib masuk `.gitignore`.
> Di `staging`/`prod`, gunakan **Secret Manager / Vault / KMS** atau env injection orchestrator.

Contoh variabel:

```env
# Aktif/nonaktif enkripsi kolom (default: false jika klien belum mengaktifkan)
FIELD_ENCRYPTION_ENABLED=true

# Versi kunci aktif untuk penulisan data baru
FIELD_ENCRYPTION_ACTIVE_KEY_VERSION=v1

# Master key AES-256 (32 byte, di-encode Base64) — dapat menyimpan lebih dari 1 versi untuk rotasi
FIELD_ENCRYPTION_KEY_V1=<BASE64_32_BYTES>
# FIELD_ENCRYPTION_KEY_V2=<BASE64_32_BYTES>

# Kunci terpisah untuk blind index HMAC-SHA256 (32 byte, di-encode Base64)
FIELD_BLIND_INDEX_KEY_V1=<BASE64_32_BYTES>

# Opsional malware scan upload dokumen (ClamAV)
MALWARE_SCAN_ENABLED=true
```

Cara membuat kunci acak 32 byte Base64 (jalankan di terminal lokal/aman, **jangan** tempel ke chat/Git):

```bash
openssl rand -base64 32
```

---

## 4. Backup Kunci (Wajib Sebelum Aktif di Produksi)

1. Simpan seluruh kunci (`FIELD_ENCRYPTION_KEY_V*` dan `FIELD_BLIND_INDEX_KEY_V*`) di **Secret Manager / KMS**.
2. Simpan **salinan *recovery key* terenkripsi secara terpisah** (mis. offline vault yang dikendalikan 2 penanggung jawab — *break-glass*).
3. **Jangan** menyimpan kunci di dalam file dump/backup PostgreSQL yang sama.
4. Catat lokasi backup & penanggung jawab di dokumentasi internal perusahaan (tanpa menuliskan nilai kuncinya).

---

## 5. Cara Mengaktifkan pada Tenant Baru (*Onboarding*)

1. Pastikan variabel runtime di Langkah 3 sudah terpasang dan backup Langkah 4 selesai.
2. Set `FIELD_ENCRYPTION_ENABLED=true` (atau flag konfigurasi `tenant` bila multi-tenant berbagi 1 instance).
3. Jalankan smoke test:
   - Simpan 1 data karyawan dummy dengan `NIK`.
   - Verifikasi langsung di PostgreSQL bahwa kolom menyimpan prefix versi (mis. `v1:...`), bukan angka NIK mentah.
   - Verifikasi di UI `hrms` bahwa data tampil ter-masking sesuai RBAC, dan cek duplikat NIK tetap bekerja lewat `blind_index`.
4. Hapus data dummy.

---

## 6. Rotasi Kunci Berkala (`v1` → `v2`)

1. Buat kunci baru (`FIELD_ENCRYPTION_KEY_V2`).
2. **Jangan hapus `FIELD_ENCRYPTION_KEY_V1` dulu.** Aplikasi harus bisa membaca `v1` dan `v2` secara bersamaan.
3. Backup `v2` (sesuai Langkah 4).
4. Ubah `FIELD_ENCRYPTION_ACTIVE_KEY_VERSION=v2` dan restart/rollout aplikasi → **seluruh penulisan baru otomatis memakai `v2`**.
5. Jalankan job migrasi *re-encrypt* bertahap di background untuk mengubah baris `key_version = 'v1'` menjadi `'v2'` (idempotent, ber-batch kecil agar tidak mengunci tabel).
6. Setelah verifikasi **0 baris** tersisa dengan `key_version = 'v1'`, baru arsipkan/cabut `v1` dari runtime (tetap simpan di arsip recovery selama backup DB lama masih ada dalam masa retensi).

---

## 7. Mengaktifkan / Mematikan pada Data yang Sudah Berjalan

> **Jangan** dijadikan *toggle* bebas di UI HR. Lakukan hanya melalui prosedur admin terjadwal + backup DB sebelum eksekusi.

- **Plaintext → Encrypted**: pasang kunci & set aktif → jalankan job *backfill/re-encrypt* untuk semua baris `key_version IS NULL` + isi `blind_index` → verifikasi jumlah baris sisa = `0`.
- **Encrypted → Plaintext** *(hanya jika kebijakan klien resmi meminta)*: wajib backup & persetujuan tertulis + audit log → jalankan job *decrypt* terotorisasi → set `FIELD_ENCRYPTION_ENABLED=false` → simpan kunci lama selama backup lama masih disimpan.

---

## 8. Uji Restore Berkala (*Disaster Recovery Drill*)

Minimal setiap kuartal (atau setiap perubahan besar/rotasi kunci):
1. Restore backup PostgreSQL ke environment **staging terisolasi**.
2. Inject kunci dari **backup recovery** (bukan dari runtime prod langsung).
3. Verifikasi sampel data `NIK`, `NPWP`, dan `nomor rekening` dapat didekripsi dengan benar dan cek duplikat `blind_index` berjalan normal.
4. Catat hasil uji restore.
