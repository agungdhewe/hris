# QA Test Scenarios: `ess/exit-clearance-signoff`

- **Modul Acuan**: [`docs/ess/modules/exit-clearance-signoff.md`](../modules/exit-clearance-signoff.md)
- **Status**: Draft (Siap Review)

---

## 1. Skenario Positif

| ID | Rule Ref | Skenario | Langkah Ringkas | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ECS-P01** | `BR-ECS-01`, `BR-ECS-03` | Atasan sign-off item serah terima | Buka tugas clearance → klik `CLEARED` → konfirmasi. | Status di `hrms/exit-clearance` langsung `CLEARED`; tercatat di `audit_log`. |
| **TC-ECS-P02** | `BR-ECS-02` | `CLIENT_SUPERVISOR` menolak item aset klien | Klik `REJECTED` + isi catatan *"ID card belum kembali"*. | Status `REJECTED`; `HARD_BLOCK` *final payroll* di `hrms` tetap aktif. |

---

## 2. Skenario Negatif

| ID | Rule Ref | Skenario | Input / Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ECS-N01** | `BR-ECS-02` | `REJECTED` tanpa catatan alasan | Kosongkan catatan. | Ditolak `400 Bad Request`. |
| **TC-ECS-N02** | §1 | Coba eksekusi `override HARD_BLOCK` dari `ess` | Hit endpoint override lewat sesi `ess`. | Ditolak `403 Forbidden`. |

---

## 3. Skenario Edge Case & Konkurensi

| ID | Rule Ref | Skenario | Kondisi Uji | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ECS-E01** | §5 | Retry sign-off saat timeout | Double-submit dengan `Idempotency-Key` sama. | Tidak menimbulkan duplikasi update/audit. |

---

## 4. Skenario Peran / RBAC & Isolasi Data

| ID | Rule Ref | Skenario | Aktor & Aksi | Hasil Diharapkan |
| :--- | :--- | :--- | :--- | :--- |
| **TC-ECS-R01** | `BR-ECS-01`, `C-02` | `CLIENT_SUPERVISOR` sign-off item klien lain | Supervisor Klien A mencoba akses item Klien B. | Ditolak `403 Forbidden`. |
| **TC-ECS-R02** | §2 | `EMPLOYEE` biasa akses modul | Hit API `/ess/exit-clearance-signoff`. | Ditolak `403 Forbidden`. |
| **TC-ECS-R03** | `BR-MP-05` | Mode *Payroll Only* | Modul `exit-clearance` dimatikan. | Menu tersembunyi & ditolak `403`/`404`. |
