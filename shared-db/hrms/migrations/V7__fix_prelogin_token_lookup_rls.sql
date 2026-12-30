-- ============================================================================
-- V7__fix_prelogin_token_lookup_rls.sql
-- Memperbaiki fungsi SECURITY DEFINER pre-login lookup agar tetap bekerja
-- ketika dimiliki oleh role non-superuser (hrms_migrator) pada tabel ber-FORCE RLS.
-- ============================================================================

CREATE POLICY prelogin_invite_hash_lookup
    ON hrms.user_invitation
    FOR SELECT
    USING (token_hash = NULLIF(current_setting('app.lookup_token_hash', true), ''));

CREATE POLICY prelogin_reset_hash_lookup
    ON hrms.password_reset_token
    FOR SELECT
    USING (token_hash = NULLIF(current_setting('app.lookup_token_hash', true), ''));

CREATE OR REPLACE FUNCTION hrms.find_invitation_tenant_by_token_hash(p_token_hash CHAR(64))
RETURNS TABLE(invitation_id BIGINT, tenant_id BIGINT, tenant_code VARCHAR)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = hrms, pg_temp
AS $$
BEGIN
    PERFORM set_config('app.lookup_token_hash', p_token_hash, true);
    RETURN QUERY
        SELECT ui.id, ui.tenant_id, t.tenant_code
        FROM hrms.user_invitation ui
        JOIN hrms.tenant t ON t.id = ui.tenant_id
        WHERE ui.token_hash = p_token_hash
          AND t.is_active = true
        LIMIT 1;
    PERFORM set_config('app.lookup_token_hash', '', true);
END;
$$;

CREATE OR REPLACE FUNCTION hrms.find_reset_token_tenant_by_hash(p_token_hash CHAR(64))
RETURNS TABLE(reset_token_id BIGINT, tenant_id BIGINT, tenant_code VARCHAR)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = hrms, pg_temp
AS $$
BEGIN
    PERFORM set_config('app.lookup_token_hash', p_token_hash, true);
    RETURN QUERY
        SELECT prt.id, prt.tenant_id, t.tenant_code
        FROM hrms.password_reset_token prt
        JOIN hrms.tenant t ON t.id = prt.tenant_id
        WHERE prt.token_hash = p_token_hash
          AND t.is_active = true
        LIMIT 1;
    PERFORM set_config('app.lookup_token_hash', '', true);
END;
$$;
