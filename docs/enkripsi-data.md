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
- `<field>_blind_index` (`CHAR(64)` NULL, terindeks): hash **HMAC-SHA256** (memakai kunci terpisah) dari format **`tenant_id + ":" + field_name + ":" + normalized_value`** (trim & hapus spasi/strip) agar dua `tenant` berbeda dengan nilai identik **tidak** menghasilkan hash yang sama (`C-03`).
- `<field>_blind_index_key_version` (`VARCHAR(16)` NULL): melacak versi kunci `FIELD_BLIND_INDEX_KEY_V*` agar mendukung rotasi kunci *blind index* dengan *dual-lookup*.

> **Catatan Isolasi Kunci Multi-Tenant**: bila beberapa klien berbagi 1 instance, penggunaan 1 set kunci global tetap dipisahkan secara logis oleh `tenant_id` pada `blind_index`; untuk klien yang mewajibkan isolasi kriptografi penuh (*key-per-tenant*), gunakan envelope encryption / KMS data key per `tenant_id`.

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
FIELD_BLIND_INDEX_ACTIVE_KEY_VERSION=v1

# Master key AES-256 (32 byte, di-encode Base64) — dapat menyimpan lebih dari 1 versi untuk rotasi
FIELD_ENCRYPTION_KEY_V1=<BASE64_32_BYTES>
# FIELD_ENCRYPTION_KEY_V2=<BASE64_32_BYTES>

# Kunci terpisah untuk blind index HMAC-SHA256 (32 byte, di-encode Base64)
FIELD_BLIND_INDEX_KEY_V1=<BASE64_32_BYTES>
# FIELD_BLIND_INDEX_KEY_V2=<BASE64_32_BYTES>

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
3. Jalankan verifikasi tanpa mengotori `audit_log` produksi (`L-03`):
   - Lakukan smoke test simpan/baca/cek duplikat `NIK` di environment **staging** dengan konfigurasi kunci yang setara.
   - Di **produksi**, gunakan *crypto self-test in-memory* saat startup/health check (uji encrypt → decrypt → blind index pada string sintetis di memori, tanpa menulis record karyawan dummy ke database produksi).

---

## 6. Rotasi Kunci Berkala (`v1` → `v2`)

### A. Rotasi `FIELD_ENCRYPTION_KEY`
1. Buat kunci baru (`FIELD_ENCRYPTION_KEY_V2`), **jangan hapus `V1` dulu** (aplikasi harus bisa membaca `v1` & `v2`).
2. Backup `V2` (sesuai Langkah 4), ubah `FIELD_ENCRYPTION_ACTIVE_KEY_VERSION=v2`, lalu rollout aplikasi.
3. Jalankan job migrasi *re-encrypt* bertahap (`key_version = 'v1'` → `'v2'`, idempotent, batch kecil).
4. Setelah verifikasi **0 baris** tersisa di `'v1'`, arsipkan/cabut `V1` dari runtime (tetap simpan di arsip recovery selama backup DB lama masih dalam retensi).

### B. Rotasi `FIELD_BLIND_INDEX_KEY` (`C-03`, `F-HIGH-05`)
1. Pasang `FIELD_BLIND_INDEX_KEY_V2` sambil mempertahankan `V1`, lalu aktifkan mode ***dual-lookup*** (cek duplikat/pencarian mencocokkan hash `v1` dan `v2`, **diserialisasi dengan `pg_advisory_xact_lock` berbasis `tenant_id`** selama jendela transisi agar dua request paralel dengan NIK sama tidak lolos bersamaan).
2. Ubah `FIELD_BLIND_INDEX_ACTIVE_KEY_VERSION=v2` untuk penulisan baru.
3. Jalankan job *re-hash* bertahap untuk memperbarui baris `blind_index_key_version = 'v1'` → `'v2'`.
4. Setelah **0 baris** tersisa di `'v1'`, matikan *dual-lookup* dan arsipkan `V1`.

---

## 7. Mengaktifkan / Mematikan pada Data yang Sudah Berjalan

> **Jangan** dijadikan *toggle* bebas di UI HR. Lakukan hanya melalui prosedur admin terjadwal + backup DB sebelum eksekusi.

- **Plaintext → Encrypted** *(wajib berurutan agar cek duplikat tidak bocor — `C-03`)*:
  1. Pasang kunci, **mulai isi `blind_index`** untuk seluruh baris baru (dan jalankan job *backfill* `blind_index` untuk semua baris lama sampai **0 baris `NULL`**).
  2. Baru aktifkan pencarian/cek duplikat berbasis `blind_index` dan jalankan job *re-encrypt* untuk seluruh baris `key_version IS NULL` → `v1`.
  3. Verifikasi **0 baris** tersisa tanpa `key_version`.
- **Encrypted → Plaintext** *(hanya jika kebijakan klien resmi meminta)*: wajib backup & persetujuan tertulis + audit log → jalankan job *decrypt* terotorisasi → set `FIELD_ENCRYPTION_ENABLED=false` → simpan kunci lama selama backup lama masih disimpan.

---

## 8. Uji Restore Berkala (*Disaster Recovery Drill*)

Minimal setiap kuartal (atau setiap perubahan besar/rotasi kunci):
1. Restore backup PostgreSQL ke environment **staging terisolasi**.
2. Inject kunci dari **backup recovery** (bukan dari runtime prod langsung).
3. Verifikasi sampel data `NIK`, `NPWP`, dan `nomor rekening` dapat didekripsi dengan benar dan cek duplikat `blind_index` berjalan normal.
4. Catat hasil uji restore.
