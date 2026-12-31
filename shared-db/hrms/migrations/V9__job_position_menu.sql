-- ============================================================================
-- V9: Pemisahan Menu Jabatan (jobPosition) dari Struktur Organisasi (orgUnit)
-- ============================================================================

INSERT INTO app_menu (menu_code, menu_group, label, module_code, sort_order, is_system_only, is_active) VALUES
('jobPosition', 'ORGANISASI', 'Jabatan', 'HRMS_CORE', 45, false, true)
ON CONFLICT (menu_code) DO NOTHING;

-- Seed default role_menu_permission untuk tenant DEMO-CORP (id=1) jika tenant id=1 ada
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM tenant WHERE id = 1) THEN
        PERFORM set_config('app.tenant_id', '1', true);

        -- SYSTEM_ADMIN: CRUD penuh pada jobPosition
        INSERT INTO role_menu_permission (tenant_id, role_code, menu_code, can_read, can_create, can_update, can_delete, can_approve) VALUES
        (1, 'SYSTEM_ADMIN',    'jobPosition', true, true,  true,  true,  true),
        -- HR_ADMIN: CRUD pada jobPosition (sama seperti orgUnit)
        (1, 'HR_ADMIN',        'jobPosition', true, true,  true,  true,  false),
        -- PAYROLL_OFFICER: read-only pada jobPosition
        (1, 'PAYROLL_OFFICER', 'jobPosition', true, false, false, false, false),
        -- AUDITOR: read-only pada jobPosition
        (1, 'AUDITOR',         'jobPosition', true, false, false, false, false)
        ON CONFLICT (tenant_id, role_code, menu_code) DO NOTHING;
    END IF;
END
$$;
