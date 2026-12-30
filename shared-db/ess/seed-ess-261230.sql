-- ============================================================================
-- Seed Data : shared-db/ess/seed-ess-261230.sql
-- Schema    : ess (Database: dev-hris)
-- Deskripsi : Sample state UI lokal ESS untuk pengguna di tenant_id = 1
--             (termasuk contoh multi-employment switcher untuk user_account_id = 12).
-- ============================================================================

BEGIN;

SET LOCAL app.tenant_id = '1';

-- 1. Preferensi pengguna ESS (termasuk 50 pengguna tambahan)
INSERT INTO ess.ess_user_preference (tenant_id, user_account_id, last_employment_id, locale, theme) VALUES
(1, 5,  5,  'id-ID', 'light'),
(1, 8,  8,  'id-ID', 'dark'),
(1, 12, 13, 'en-US', 'light');

INSERT INTO ess.ess_user_preference (tenant_id, user_account_id, last_employment_id, locale, theme)
SELECT
    1,
    gs,
    gs + 1,
    CASE WHEN gs % 5 = 0 THEN 'en-US' ELSE 'id-ID' END,
    CASE WHEN gs % 3 = 0 THEN 'dark' ELSE 'light' END
FROM generate_series(14, 63) AS gs;

-- 2. Draft pengajuan sementara di ESS
INSERT INTO ess.ess_draft_request (tenant_id, user_account_id, employment_id, request_type, draft_payload) VALUES
(1, 5, 5, 'LEAVE', '{"leaveTypeCode": "ANNUAL", "startDate": "2027-01-05", "endDate": "2027-01-06", "reason": "Keperluan keluarga"}');

COMMIT;
