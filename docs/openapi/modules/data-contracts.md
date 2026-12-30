# Modul: Kontrak Data Bersama (`openapi/data-contracts`)

- **Status**: Draft (Siap Review)
- **Versi Cakupan**: v1 (Fase 3 — `openapi`, sesuai `P-18`)
- **Pemilik Bisnis**: System Architect / Tech Lead
- **Tanggal Pembaruan**: 2026-12-30

---

## 1. Tujuan & Ruang Lingkup

Menjaga kesepakatan skema DTO, event, enum, error response, dan *versioning* antara `contracts/` (`hris.contracts.v1.*`), **`contracts/openapi.yaml`**, `hrms`, dan `openapi` agar perubahan tidak memutus integrasi partner.

### In-Scope (v1)
- Kontrak `v1` untuk: `ExternalAttendanceLogRequest`/`Response`, `AttendedEmployeePage`, `ResignedEmployeePage`, dan `ErrorResponse`.
- Aturan *backward compatibility* & *versioning* eksplisit (`v1` → `v2`).
- Penolakan field tak dikenal (`additionalProperties: false` pada request mutasi).

---

## 2. Aktor, Peran & Hak Akses (RBAC)

- Dikelola oleh tim engineering/arsitek melalui *code review* pada modul **`contracts/`** dan **`contracts/openapi.yaml`**.

---

## 3. Aturan Bisnis & Validasi

- **`BR-DCT-01` — Single Source of Truth**: Perubahan endpoint/payload eksternal wajib memperbarui **`contracts/openapi.yaml`** dan DTO Java `record` di `hris.contracts.v1.*` terlebih dahulu sebelum kode implementasi.
- **`BR-DCT-02` — Wajib `company_code` & Timestamp ISO-8601 Offset**: Seluruh kontrak request/query eksternal wajib memuat `company_code` (`P-18`); timestamp wajib ISO-8601 lengkap dengan offset zona waktu atau `Z` (UTC).
- **`BR-DCT-03` — Backward Compatibility**: Menambah field opsional diperbolehkan pada versi minor; menghapus/mengubah tipe field wajib naik versi mayor (`/api/v2/...` dan `hris.contracts.v2.*`).
- **`BR-DCT-04` — Strict Schema Validation**: Request mutasi menolak field tak dikenal (`additionalProperties: false`).

---

## 4. Data Utama, Dokumen, Penghapusan & Audit

- File kontrak: `contracts/openapi.yaml` dan `contracts/src/main/java/hris/contracts/v1/**`.
- Kebijakan penghapusan: versi kontrak yang masih digunakan partner **`IMMUTABLE`** sampai masa *deprecation* berakhir.

---

## 5. Idempotency, Lock Period & Konkurensi

- Header `Idempotency-Key` (UUID) didefinisikan wajib pada kontrak mutasi.

---

## 6. Dampak Lintas Sub-Project & Kontrak Data

- Menjadi jembatan *compile-time* dan dokumentasi antara `hrms` dan `openapi` tanpa dependensi runtime silang.

---

## 7. Pertanyaan Terbuka

- Tidak ada pertanyaan terbuka tambahan khusus modul ini.
