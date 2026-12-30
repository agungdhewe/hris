-- ============================================================================
-- HRMS Migration V3: Fungsi SECURITY DEFINER terbatas untuk Pre-Login Lookup
-- Memungkinkan resolusi tenant_id dari token_hash undangan / reset password
-- sebelum app.tenant_id di-set pada transaksi (C-02 / F-CRIT-01).
-- ============================================================================

SET search_path TO hrms;

CREATE OR REPLACE FUNCTION find_invitation_tenant_by_token_hash(p_token_hash CHAR(64))
RETURNS TABLE (
    invitation_id BIGINT,
    tenant_id     BIGINT,
    tenant_code   VARCHAR(50)
)
LANGUAGE sql
SECURITY DEFINER
SET search_path = hrms, pg_temp
AS $$
    SELECT ui.id, ui.tenant_id, t.tenant_code
    FROM hrms.user_invitation ui
    JOIN hrms.tenant t ON t.id = ui.tenant_id
    WHERE ui.token_hash = p_token_hash
      AND t.is_active = true
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION find_reset_token_tenant_by_hash(p_token_hash CHAR(64))
RETURNS TABLE (
    reset_token_id BIGINT,
    tenant_id      BIGINT,
    tenant_code    VARCHAR(50)
)
LANGUAGE sql
SECURITY DEFINER
SET search_path = hrms, pg_temp
AS $$
    SELECT prt.id, prt.tenant_id, t.tenant_code
    FROM hrms.password_reset_token prt
    JOIN hrms.tenant t ON t.id = prt.tenant_id
    WHERE prt.token_hash = p_token_hash
      AND t.is_active = true
    LIMIT 1;
$$;

COMMENT ON FUNCTION find_invitation_tenant_by_token_hash(CHAR) IS 'Pre-login lookup terbatas untuk mendapatkan tenant_id dari token_hash undangan.';
COMMENT ON FUNCTION find_reset_token_tenant_by_hash(CHAR) IS 'Pre-login lookup terbatas untuk mendapatkan tenant_id dari token_hash reset password.';
