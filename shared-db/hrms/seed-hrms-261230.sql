-- ============================================================================
-- Seed Data : shared-db/hris/seed-hris-261230.sql
-- Schema    : hrms (Database: dev-hris)
-- Deskripsi : Sample data 14 karyawan (13 person, 14 employment) untuk
--             mewakili skenario 1 perusahaan, multi-site, outsourcing,
--             multi-employment, RBAC, dan variasi status kepegawaian/pajak.
-- ============================================================================

BEGIN;

-- 1. Tenant (Global non-RLS)
INSERT INTO hrms.tenant (id, tenant_code, name, is_active)
VALUES (1, 'DEMO-CORP', 'PT Demo Nusantara Group', true);

-- Set konteks RLS untuk tenant_id = 1
SET LOCAL app.tenant_id = '1';

-- 2. Company (1 Internal + 1 Client untuk skenario outsourcing)
INSERT INTO hrms.company (id, tenant_id, company_code, name, company_type, is_active) VALUES
(1, 1, 'PT-NUSA',  'PT Nusantara Sejahtera',       'INTERNAL', true),
(2, 1, 'PT-KLIEN', 'PT Mitra Klien Teknologi Tbk', 'CLIENT',   true);

-- 3. Tax Office (KPP)
INSERT INTO hrms.tax_office (id, tenant_id, company_id, tax_office_code, kpp_code, kpp_name, npwp_branch, nitku, is_active) VALUES
(1, 1, 1, 'KPP-JKT-01', '011', 'KPP Pratama Jakarta Setiabudi Satu', '0123456789012000', '0123456789012000000001', true),
(2, 1, 1, 'KPP-MKS-01', '801', 'KPP Pratama Makassar Utara',         '0123456789012001', '0123456789012000000002', true);

-- 4. Site (Kantor Pusat Jakarta + Cabang Makassar + Site Klien)
INSERT INTO hrms.site (id, tenant_id, company_id, tax_office_id, site_code, name, city, address, timezone, is_head_office, is_active) VALUES
(1, 1, 1, 1,    'HO-JKT',    'Kantor Pusat Jakarta', 'Jakarta Selatan', 'Jl. Jend. Sudirman Kav. 52', 'Asia/Jakarta',  true,  true),
(2, 1, 1, 2,    'CAB-MKS',   'Cabang Makassar',      'Makassar',        'Jl. A.P. Pettarani No. 18',  'Asia/Makassar', false, true),
(3, 1, 2, NULL, 'KLIEN-JKT', 'Site Klien Sudirman',  'Jakarta Pusat',   'Jl. M.H. Thamrin No. 10',    'Asia/Jakarta',  true,  true);

-- 5. Org Unit
INSERT INTO hrms.org_unit (id, tenant_id, company_id, parent_unit_id, unit_code, name, is_active) VALUES
(1, 1, 1, NULL, 'CORP', 'Corporate & HR',         true),
(2, 1, 1, 1,    'FIN',  'Finance & Payroll',      true),
(3, 1, 1, 1,    'TECH', 'Information Technology', true),
(4, 1, 1, 1,    'OPS',  'Operations & Outsourcing', true),
(5, 1, 2, NULL, 'CL-IT','Client IT Division',     true);

-- 6. Job Position
INSERT INTO hrms.job_position (id, tenant_id, company_id, position_code, name, grade_code, is_active) VALUES
(1, 1, 1, 'HR-ADM',  'HR Administrator',        'G4', true),
(2, 1, 1, 'PAY-OFF', 'Payroll Officer',         'G4', true),
(3, 1, 1, 'ENG-MGR', 'Engineering Manager',     'G6', true),
(4, 1, 1, 'SWE',     'Software Engineer',       'G3', true),
(5, 1, 1, 'OPS-STF', 'Operations Staff',        'G2', true),
(6, 1, 2, 'CL-SUP',  'Client Supervisor',       'G5', true);

-- 7. Pay Group
INSERT INTO hrms.pay_group (id, tenant_id, company_id, pay_group_code, name, frequency, attendance_cutoff_day, pay_day, is_active) VALUES
(1, 1, 1, 'PG-MONTHLY', 'Bulanan Reguler', 'MONTHLY', 20, 25, true);

-- 8. Module Toggle
INSERT INTO hrms.module_toggle (tenant_id, company_id, module_code, is_enabled) VALUES
(1, NULL, 'HRMS_CORE',  true),
(1, NULL, 'ATTENDANCE', true),
(1, NULL, 'LEAVE',      true),
(1, NULL, 'PAYROLL',    true),
(1, NULL, 'ESS',        true);

-- 9. Announcement
INSERT INTO hrms.announcement (tenant_id, company_id, title, body, published_at, is_active) VALUES
(1, 1, 'Selamat Datang di HRIS Baru', 'Silakan lengkapi profil dan cek jadwal shift Anda melalui ESS.', now(), true);

-- 10. Person (13 orang -> 14 employment, karena person_id=12 memiliki 2 employment)
INSERT INTO hrms.person (id, tenant_id, full_name, birth_date, gender, personal_email, phone, nik_value, nik_blind_index) VALUES
(1,  1, 'Budi Santoso',       '1988-03-12', 'MALE',   'budi.santoso@example.com',   '0811100001', 'ENC:3174011203880001', 'b001000000000000000000000000000000000000000000000000000000000001'),
(2,  1, 'Siti Aminah',        '1990-07-21', 'FEMALE', 'siti.aminah@example.com',    '0811100002', 'ENC:3174016107900002', 'b001000000000000000000000000000000000000000000000000000000000002'),
(3,  1, 'Andi Wijaya',        '1985-11-05', 'MALE',   'andi.wijaya@example.com',    '0811100003', 'ENC:3174010511850003', 'b001000000000000000000000000000000000000000000000000000000000003'),
(4,  1, 'Rina Kusuma',        '1987-02-14', 'FEMALE', 'rina.kusuma@example.com',    '0811100004', 'ENC:3174015402870004', 'b001000000000000000000000000000000000000000000000000000000000004'),
(5,  1, 'Dewi Lestari',       '1994-05-19', 'FEMALE', 'dewi.lestari@example.com',   '0811100005', 'ENC:3174015905940005', 'b001000000000000000000000000000000000000000000000000000000000005'),
(6,  1, 'Eko Prasetyo',       '1993-09-08', 'MALE',   'eko.prasetyo@example.com',   '0811100006', 'ENC:3174010809930006', 'b001000000000000000000000000000000000000000000000000000000000006'),
(7,  1, 'Fajar Nugroho',      '1996-01-25', 'MALE',   'fajar.nugroho@example.com',  '0811100007', 'ENC:3174012501960007', 'b001000000000000000000000000000000000000000000000000000000000007'),
(8,  1, 'Gita Permata',       '1995-08-30', 'FEMALE', 'gita.permata@example.com',   '0811100008', 'ENC:7371017008950008', 'b001000000000000000000000000000000000000000000000000000000000008'),
(9,  1, 'Hendra Gunawan',     '1992-12-03', 'MALE',   'hendra.gunawan@example.com', '0811100009', 'ENC:3174010312920009', 'b001000000000000000000000000000000000000000000000000000000000009'),
(10, 1, 'Indah Sari',         '1997-04-17', 'FEMALE', 'indah.sari@example.com',     '0811100010', 'ENC:3174015704970010', 'b001000000000000000000000000000000000000000000000000000000000010'),
(11, 1, 'Joko Susilo',        '1991-06-22', 'MALE',   'joko.susilo@example.com',    '0811100011', 'ENC:3174012206910011', 'b001000000000000000000000000000000000000000000000000000000000011'),
(12, 1, 'Kartika Putri',      '1994-10-11', 'FEMALE', 'kartika.putri@example.com',  '0811100012', 'ENC:3174015110940012', 'b001000000000000000000000000000000000000000000000000000000000012'),
(13, 1, 'Lukman Hakim',       '1989-07-04', 'MALE',   'lukman.hakim@example.com',   '0811100013', 'ENC:3174010407890013', 'b001000000000000000000000000000000000000000000000000000000000013');

-- 11. User Account (password_hash placeholder Argon2id)
INSERT INTO hrms.user_account (id, tenant_id, person_id, username, email, password_hash, mfa_enabled, status) VALUES
(1,  1, 1,  'budi.hr',       'budi.santoso@example.com',   '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', true,  'ACTIVE'),
(2,  1, 2,  'siti.payroll',  'siti.aminah@example.com',    '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', true,  'ACTIVE'),
(3,  1, 3,  'andi.mgr',      'andi.wijaya@example.com',    '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'ACTIVE'),
(4,  1, 4,  'rina.client',   'rina.kusuma@example.com',    '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'ACTIVE'),
(5,  1, 5,  'dewi.swe',      'dewi.lestari@example.com',   '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'ACTIVE'),
(6,  1, 6,  'eko.swe',       'eko.prasetyo@example.com',   '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'ACTIVE'),
(7,  1, 7,  'fajar.pkwt',    'fajar.nugroho@example.com',  '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'ACTIVE'),
(8,  1, 8,  'gita.mks',      'gita.permata@example.com',   '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'ACTIVE'),
(9,  1, 9,  'hendra.out',    'hendra.gunawan@example.com', '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'ACTIVE'),
(10, 1, 10, 'indah.bench',   'indah.sari@example.com',     '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'ACTIVE'),
(11, 1, 11, 'joko.resign',   'joko.susilo@example.com',    '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'DISABLED'),
(12, 1, 12, 'kartika.multi', 'kartika.putri@example.com',  '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'ACTIVE'),
(13, 1, 13, 'lukman.term',   'lukman.hakim@example.com',   '$argon2id$v=19$m=65536,t=3,p=1$demo$hash', false, 'LOCKED');

-- 12. Role Assignment
INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type, scope_company_id, scope_unit_id, is_active) VALUES
(1, 1,  'HR_ADMIN',          'TENANT',           NULL, NULL, true),
(1, 2,  'PAYROLL_OFFICER',   'EMPLOYER_COMPANY', 1,    NULL, true),
(1, 3,  'MANAGER',           'UNIT',             1,    3,    true),
(1, 4,  'CLIENT_SUPERVISOR', 'WORK_COMPANY',     2,    NULL, true),
(1, 5,  'EMPLOYEE',          'OWN',              NULL, NULL, true),
(1, 6,  'EMPLOYEE',          'OWN',              NULL, NULL, true),
(1, 7,  'EMPLOYEE',          'OWN',              NULL, NULL, true),
(1, 8,  'EMPLOYEE',          'OWN',              NULL, NULL, true),
(1, 9,  'EMPLOYEE',          'OWN',              NULL, NULL, true),
(1, 10, 'EMPLOYEE',          'OWN',              NULL, NULL, true),
(1, 12, 'EMPLOYEE',          'OWN',              NULL, NULL, true);

-- 13. Employment (14 records: 13 person, person 12 punya 2 employment)
INSERT INTO hrms.employment (id, tenant_id, person_id, employer_company_id, employee_code, employment_type, employment_status, join_date, end_date, pay_group_id, tax_category, tax_method, ptkp_status) VALUES
(1,  1, 1,  1, 'EMP-001', 'PERMANENT', 'ACTIVE',     '2022-01-10', NULL,         1, 'TER_A', 'GROSS',    'K/1'),
(2,  1, 2,  1, 'EMP-002', 'PERMANENT', 'ACTIVE',     '2022-03-01', NULL,         1, 'TER_A', 'GROSS_UP', 'TK/0'),
(3,  1, 3,  1, 'EMP-003', 'PERMANENT', 'ACTIVE',     '2021-06-15', NULL,         1, 'TER_B', 'GROSS',    'K/2'),
(4,  1, 4,  2, 'CLI-001', 'PERMANENT', 'ACTIVE',     '2023-01-05', NULL,         1, 'TER_A', 'GROSS',    'K/0'),
(5,  1, 5,  1, 'EMP-004', 'PERMANENT', 'ACTIVE',     '2023-05-02', NULL,         1, 'TER_A', 'GROSS',    'TK/0'),
(6,  1, 6,  1, 'EMP-005', 'PERMANENT', 'ACTIVE',     '2023-07-01', NULL,         1, 'TER_A', 'GROSS_UP', 'K/0'),
(7,  1, 7,  1, 'EMP-006', 'PKWT',      'ACTIVE',     '2025-01-15', '2026-01-14', 1, 'TER_A', 'NETT',     'TK/0'),
(8,  1, 8,  1, 'EMP-007', 'PERMANENT', 'ACTIVE',     '2024-02-01', NULL,         1, 'TER_A', 'GROSS',    'TK/0'),
(9,  1, 9,  1, 'EMP-008', 'PKWT',      'ACTIVE',     '2024-08-01', '2026-07-31', 1, 'TER_A', 'NETT',     'K/1'),
(10, 1, 10, 1, 'EMP-009', 'PKWT',      'BENCH',      '2025-03-01', NULL,         1, 'TER_A', 'GROSS',    'TK/0'),
(11, 1, 11, 1, 'EMP-010', 'PERMANENT', 'RESIGNED',   '2021-02-01', '2026-11-30', 1, 'TER_A', 'GROSS',    'K/0'),
(12, 1, 12, 1, 'EMP-011', 'PERMANENT', 'ACTIVE',     '2023-09-01', NULL,         1, 'TER_A', 'GROSS',    'TK/0'),
(13, 1, 12, 2, 'CLI-002', 'PKWT',      'ACTIVE',     '2025-06-01', NULL,         1, 'TER_A', 'NETT',     'TK/0'),
(14, 1, 13, 1, 'EMP-012', 'PERMANENT', 'TERMINATED', '2020-04-01', '2026-10-15', 1, 'TER_B', 'GROSS',    'K/2');

-- 14. Employment Bank Account (variasi primary + non-primary)
INSERT INTO hrms.employment_bank_account (tenant_id, employment_id, bank_code, account_holder_name, account_number_value, is_primary, is_active) VALUES
(1, 1,  'BCA',     'Budi Santoso',   'ENC:1234567890', true,  true),
(1, 2,  'MANDIRI', 'Siti Aminah',    'ENC:2345678901', true,  true),
(1, 5,  'BCA',     'Dewi Lestari',   'ENC:3456789012', true,  true),
(1, 5,  'BNI',     'Dewi Lestari',   'ENC:9999999999', false, true),
(1, 12, 'BRI',     'Kartika Putri',  'ENC:4567890123', true,  true),
(1, 13, 'BCA',     'Kartika Putri',  'ENC:5678901234', true,  true);

-- 15. Assignment (14 records)
INSERT INTO hrms.assignment (tenant_id, employment_id, work_company_id, site_id, unit_id, position_id, manager_user_account_id, is_primary, status, valid_from, valid_to) VALUES
(1, 1,  1, 1, 1, 1, NULL, true, 'ACTIVE', '2022-01-10', NULL),
(1, 2,  1, 1, 2, 2, 1,    true, 'ACTIVE', '2022-03-01', NULL),
(1, 3,  1, 1, 3, 3, 1,    true, 'ACTIVE', '2021-06-15', NULL),
(1, 4,  2, 3, 5, 6, NULL, true, 'ACTIVE', '2023-01-05', NULL),
(1, 5,  1, 1, 3, 4, 3,    true, 'ACTIVE', '2023-05-02', NULL),
(1, 6,  1, 1, 3, 4, 3,    true, 'ACTIVE', '2023-07-01', NULL),
(1, 7,  1, 1, 3, 4, 3,    true, 'ACTIVE', '2025-01-15', '2026-01-14'),
(1, 8,  1, 2, 4, 5, 3,    true, 'ACTIVE', '2024-02-01', NULL),
(1, 9,  2, 3, 5, 4, 4,    true, 'ACTIVE', '2024-08-01', '2026-07-31'),
(1, 10, 1, 1, 4, 5, 1,    true, 'BENCH',  '2025-03-01', NULL),
(1, 11, 1, 1, 3, 4, 3,    true, 'ENDED',  '2021-02-01', '2026-11-30'),
(1, 12, 1, 1, 3, 4, 3,    true, 'ACTIVE', '2023-09-01', NULL),
(1, 13, 2, 3, 5, 4, 4,    true, 'ACTIVE', '2025-06-01', NULL),
(1, 14, 1, 1, 4, 5, 1,    true, 'ENDED',  '2020-04-01', '2026-10-15');

-- 16. Generate 140 karyawan tambahan (total 154 employment) via generate_series
INSERT INTO hrms.person (id, tenant_id, full_name, birth_date, gender, personal_email, phone, nik_value, nik_blind_index)
SELECT
    gs,
    1,
    'Karyawan Demo ' || LPAD(gs::text, 3, '0'),
    DATE '1985-01-01' + ((gs * 97) % 4500),
    CASE WHEN gs % 2 = 0 THEN 'MALE' ELSE 'FEMALE' END,
    'karyawan.' || LPAD(gs::text, 3, '0') || '@example.com',
    '0812' || LPAD(gs::text, 8, '0'),
    'ENC:317401' || LPAD(gs::text, 10, '0'),
    'b001' || LPAD(gs::text, 60, '0')
FROM generate_series(14, 153) AS gs;

INSERT INTO hrms.user_account (id, tenant_id, person_id, username, email, password_hash, mfa_enabled, status)
SELECT
    gs,
    1,
    gs,
    'user.' || LPAD(gs::text, 3, '0'),
    'karyawan.' || LPAD(gs::text, 3, '0') || '@example.com',
    '$argon2id$v=19$m=65536,t=3,p=1$demo$hash',
    false,
    CASE
        WHEN gs % 25 = 0 THEN 'DISABLED'
        WHEN gs % 37 = 0 THEN 'LOCKED'
        ELSE 'ACTIVE'
    END
FROM generate_series(14, 153) AS gs;

INSERT INTO hrms.role_assignment (tenant_id, user_account_id, role_code, scope_type, is_active)
SELECT
    1,
    gs,
    'EMPLOYEE',
    'OWN',
    true
FROM generate_series(14, 153) AS gs;

INSERT INTO hrms.employment (id, tenant_id, person_id, employer_company_id, employee_code, employment_type, employment_status, join_date, end_date, pay_group_id, tax_category, tax_method, ptkp_status)
SELECT
    gs + 1,
    1,
    gs,
    CASE WHEN gs % 5 = 0 THEN 2 ELSE 1 END,
    'EMP-' || LPAD((gs + 1)::text, 3, '0'),
    CASE WHEN gs % 3 = 0 THEN 'PKWT' ELSE 'PERMANENT' END,
    CASE
        WHEN gs % 25 = 0 THEN 'RESIGNED'
        WHEN gs % 19 = 0 THEN 'BENCH'
        ELSE 'ACTIVE'
    END,
    DATE '2021-01-01' + ((gs * 13) % 1400),
    CASE WHEN gs % 25 = 0 THEN DATE '2026-11-30' ELSE NULL END,
    1,
    CASE WHEN gs % 4 = 0 THEN 'TER_B' ELSE 'TER_A' END,
    CASE (gs % 3)
        WHEN 0 THEN 'GROSS'
        WHEN 1 THEN 'NETT'
        ELSE 'GROSS_UP'
    END,
    CASE (gs % 4)
        WHEN 0 THEN 'TK/0'
        WHEN 1 THEN 'K/0'
        WHEN 2 THEN 'K/1'
        ELSE 'K/2'
    END
FROM generate_series(14, 153) AS gs;

INSERT INTO hrms.employment_bank_account (tenant_id, employment_id, bank_code, account_holder_name, account_number_value, is_primary, is_active)
SELECT
    1,
    gs + 1,
    CASE (gs % 4)
        WHEN 0 THEN 'BCA'
        WHEN 1 THEN 'MANDIRI'
        WHEN 2 THEN 'BNI'
        ELSE 'BRI'
    END,
    'Karyawan Demo ' || LPAD(gs::text, 3, '0'),
    'ENC:' || LPAD((1000000000 + gs)::text, 10, '0'),
    true,
    true
FROM generate_series(14, 153) AS gs;

INSERT INTO hrms.assignment (tenant_id, employment_id, work_company_id, site_id, unit_id, position_id, manager_user_account_id, is_primary, status, valid_from, valid_to)
SELECT
    1,
    gs + 1,
    CASE WHEN gs % 5 = 0 THEN 2 ELSE 1 END,
    CASE
        WHEN gs % 5 = 0 THEN 3
        WHEN gs % 4 = 0 THEN 2
        ELSE 1
    END,
    CASE
        WHEN gs % 5 = 0 THEN 5
        WHEN gs % 2 = 0 THEN 3
        ELSE 4
    END,
    CASE
        WHEN gs % 2 = 0 THEN 4
        ELSE 5
    END,
    CASE WHEN gs % 5 = 0 THEN 4 ELSE 3 END,
    true,
    CASE
        WHEN gs % 25 = 0 THEN 'ENDED'
        WHEN gs % 19 = 0 THEN 'BENCH'
        ELSE 'ACTIVE'
    END,
    DATE '2021-01-01' + ((gs * 13) % 1400),
    CASE WHEN gs % 25 = 0 THEN DATE '2026-11-30' ELSE NULL END
FROM generate_series(14, 153) AS gs;

-- 17. Audit Log (1 contoh seed event)
INSERT INTO hrms.audit_log (tenant_id, company_id, actor_type, actor_id, actor_role, action, entity_type, entity_id, reason, correlation_id)
VALUES (1, 1, 'SYSTEM_JOB', NULL, 'SYSTEM', 'SEED_INIT', 'TENANT', '1', 'Initial development seed data', 'seed-261230-001');

-- Sinkronkan sequence IDENTITY agar insert berikutnya tidak bentrok
SELECT setval(pg_get_serial_sequence('hrms.tenant', 'id'), (SELECT MAX(id) FROM hrms.tenant));
SELECT setval(pg_get_serial_sequence('hrms.company', 'id'), (SELECT MAX(id) FROM hrms.company));
SELECT setval(pg_get_serial_sequence('hrms.tax_office', 'id'), (SELECT MAX(id) FROM hrms.tax_office));
SELECT setval(pg_get_serial_sequence('hrms.site', 'id'), (SELECT MAX(id) FROM hrms.site));
SELECT setval(pg_get_serial_sequence('hrms.org_unit', 'id'), (SELECT MAX(id) FROM hrms.org_unit));
SELECT setval(pg_get_serial_sequence('hrms.job_position', 'id'), (SELECT MAX(id) FROM hrms.job_position));
SELECT setval(pg_get_serial_sequence('hrms.pay_group', 'id'), (SELECT MAX(id) FROM hrms.pay_group));
SELECT setval(pg_get_serial_sequence('hrms.person', 'id'), (SELECT MAX(id) FROM hrms.person));
SELECT setval(pg_get_serial_sequence('hrms.user_account', 'id'), (SELECT MAX(id) FROM hrms.user_account));
SELECT setval(pg_get_serial_sequence('hrms.employment', 'id'), (SELECT MAX(id) FROM hrms.employment));

COMMIT;
