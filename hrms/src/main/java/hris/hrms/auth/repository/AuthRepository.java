package hris.hrms.auth.repository;

import hris.hrms.auth.domain.AuthModels.PasswordResetTokenRow;
import hris.hrms.auth.domain.AuthModels.PreloginTokenTenant;
import hris.hrms.auth.domain.AuthModels.TenantInfo;
import hris.hrms.auth.domain.AuthModels.UserAccountRow;
import hris.hrms.auth.domain.AuthModels.UserInvitationRow;
import hris.hrms.auth.domain.InvitationStatus;
import hris.hrms.auth.dto.InviteSummaryResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Repositori akses data autentikasi, undangan pengguna, dan reset password.
 * Seluruh query tabel ber-RLS dijalankan di dalam transaksi yang sudah menyetel {@code app.tenant_id}.
 */
@Repository
public class AuthRepository {

    private final JdbcTemplate jdbcTemplate;

    public AuthRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public Optional<TenantInfo> findActiveTenantByCode(String tenantCode) {
        List<TenantInfo> rows = jdbcTemplate.query(
                """
                SELECT id, tenant_code, name, is_active
                FROM hrms.tenant
                WHERE lower(tenant_code) = lower(?) AND is_active = true
                """,
                (rs, rowNum) -> new TenantInfo(
                        rs.getLong("id"),
                        rs.getString("tenant_code"),
                        rs.getString("name"),
                        rs.getBoolean("is_active")
                ),
                tenantCode
        );
        return rows.stream().findFirst();
    }

    public int countActiveTenants() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM hrms.tenant WHERE is_active = true",
                Integer.class
        );
        return count != null ? count : 0;
    }

    public Optional<TenantInfo> findSingleActiveTenant() {
        List<TenantInfo> rows = jdbcTemplate.query(
                "SELECT id, tenant_code, name, is_active FROM hrms.tenant WHERE is_active = true ORDER BY id LIMIT 2",
                (rs, rowNum) -> new TenantInfo(
                        rs.getLong("id"),
                        rs.getString("tenant_code"),
                        rs.getString("name"),
                        rs.getBoolean("is_active")
                )
        );
        return rows.size() == 1 ? Optional.of(rows.getFirst()) : Optional.empty();
    }

    public Optional<PreloginTokenTenant> findInvitationTenantByTokenHash(String tokenHash) {
        List<PreloginTokenTenant> rows = jdbcTemplate.query(
                "SELECT invitation_id, tenant_id, tenant_code FROM hrms.find_invitation_tenant_by_token_hash(?)",
                (rs, rowNum) -> new PreloginTokenTenant(
                        rs.getLong("invitation_id"),
                        rs.getLong("tenant_id"),
                        rs.getString("tenant_code")
                ),
                tokenHash
        );
        return rows.stream().findFirst();
    }

    public Optional<PreloginTokenTenant> findResetTokenTenantByHash(String tokenHash) {
        List<PreloginTokenTenant> rows = jdbcTemplate.query(
                "SELECT reset_token_id, tenant_id, tenant_code FROM hrms.find_reset_token_tenant_by_hash(?)",
                (rs, rowNum) -> new PreloginTokenTenant(
                        rs.getLong("reset_token_id"),
                        rs.getLong("tenant_id"),
                        rs.getString("tenant_code")
                ),
                tokenHash
        );
        return rows.stream().findFirst();
    }

    public Optional<UserAccountRow> findUserByUsernameOrEmail(long tenantId, String identifier) {
        List<UserAccountRow> rows = jdbcTemplate.query(
                """
                SELECT id, tenant_id, person_id, username, email, password_hash, mfa_enabled, mfa_secret_enc, status
                FROM hrms.user_account
                WHERE tenant_id = ? AND (lower(username) = lower(?) OR lower(email) = lower(?))
                LIMIT 1
                """,
                (rs, rowNum) -> new UserAccountRow(
                        rs.getLong("id"),
                        rs.getLong("tenant_id"),
                        (Long) rs.getObject("person_id"),
                        rs.getString("username"),
                        rs.getString("email"),
                        rs.getString("password_hash"),
                        rs.getBoolean("mfa_enabled"),
                        rs.getString("mfa_secret_enc"),
                        rs.getString("status")
                ),
                tenantId, identifier, identifier
        );
        return rows.stream().findFirst();
    }

    public Optional<UserAccountRow> findUserById(long tenantId, long userId) {
        List<UserAccountRow> rows = jdbcTemplate.query(
                """
                SELECT id, tenant_id, person_id, username, email, password_hash, mfa_enabled, mfa_secret_enc, status
                FROM hrms.user_account
                WHERE tenant_id = ? AND id = ?
                """,
                (rs, rowNum) -> new UserAccountRow(
                        rs.getLong("id"),
                        rs.getLong("tenant_id"),
                        (Long) rs.getObject("person_id"),
                        rs.getString("username"),
                        rs.getString("email"),
                        rs.getString("password_hash"),
                        rs.getBoolean("mfa_enabled"),
                        rs.getString("mfa_secret_enc"),
                        rs.getString("status")
                ),
                tenantId, userId
        );
        return rows.stream().findFirst();
    }

    public List<String> findActiveRolesByUserId(long tenantId, long userId) {
        return jdbcTemplate.queryForList(
                """
                SELECT DISTINCT role_code
                FROM hrms.role_assignment
                WHERE tenant_id = ? AND user_account_id = ? AND is_active = true
                ORDER BY role_code
                """,
                String.class,
                tenantId, userId
        );
    }

    public void updateLastLogin(long tenantId, long userId, Instant now) {
        jdbcTemplate.update(
                "UPDATE hrms.user_account SET last_login_at = ?, updated_at = ? WHERE tenant_id = ? AND id = ?",
                Timestamp.from(now), Timestamp.from(now), tenantId, userId
        );
    }

    public void updatePasswordHash(long tenantId, long userId, String passwordHash, Instant now) {
        jdbcTemplate.update(
                """
                UPDATE hrms.user_account
                SET password_hash = ?, updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ?
                """,
                passwordHash, Timestamp.from(now), userId, tenantId, userId
        );
    }

    public void enableMfa(long tenantId, long userId, String mfaSecretEnc, Instant now) {
        jdbcTemplate.update(
                """
                UPDATE hrms.user_account
                SET mfa_enabled = true, mfa_secret_enc = ?, updated_at = ?, updated_by = ?, version = version + 1
                WHERE tenant_id = ? AND id = ?
                """,
                mfaSecretEnc, Timestamp.from(now), userId, tenantId, userId
        );
    }

    public boolean existsUserByEmail(long tenantId, String normalizedEmail) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM hrms.user_account WHERE tenant_id = ? AND lower(email) = lower(?))",
                Boolean.class,
                tenantId, normalizedEmail
        );
        return Boolean.TRUE.equals(exists);
    }

    public boolean existsUserByUsername(long tenantId, String username) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM hrms.user_account WHERE tenant_id = ? AND lower(username) = lower(?))",
                Boolean.class,
                tenantId, username
        );
        return Boolean.TRUE.equals(exists);
    }

    public boolean existsPendingInvitationByEmail(long tenantId, String normalizedEmail) {
        Boolean exists = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS(
                    SELECT 1 FROM hrms.user_invitation
                    WHERE tenant_id = ? AND lower(email) = lower(?) AND status = 'PENDING'
                )
                """,
                Boolean.class,
                tenantId, normalizedEmail
        );
        return Boolean.TRUE.equals(exists);
    }

    public long insertInvitation(
            long tenantId,
            Long personId,
            String normalizedEmail,
            String roleCode,
            String scopeType,
            Long scopeCompanyId,
            Long scopeSiteId,
            Long scopeUnitId,
            String tokenHash,
            Instant expiresAt,
            long invitedBy
    ) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.user_invitation (
                    tenant_id, person_id, email, role_code, scope_type,
                    scope_company_id, scope_site_id, scope_unit_id,
                    token_hash, status, expires_at, invited_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, personId, normalizedEmail, roleCode, scopeType,
                scopeCompanyId, scopeSiteId, scopeUnitId,
                tokenHash, Timestamp.from(expiresAt), invitedBy
        );
        return Objects.requireNonNull(id);
    }

    public Optional<UserInvitationRow> findInvitationById(long tenantId, long invitationId) {
        List<UserInvitationRow> rows = jdbcTemplate.query(
                """
                SELECT id, tenant_id, person_id, email, role_code, scope_type,
                       scope_company_id, scope_site_id, scope_unit_id,
                       token_hash, status, expires_at, invited_by, accepted_user_id, accepted_at, created_at
                FROM hrms.user_invitation
                WHERE tenant_id = ? AND id = ?
                """,
                (rs, rowNum) -> mapInvitation(rs),
                tenantId, invitationId
        );
        return rows.stream().findFirst();
    }

    public Optional<UserInvitationRow> findInvitationByTokenHash(long tenantId, String tokenHash) {
        List<UserInvitationRow> rows = jdbcTemplate.query(
                """
                SELECT id, tenant_id, person_id, email, role_code, scope_type,
                       scope_company_id, scope_site_id, scope_unit_id,
                       token_hash, status, expires_at, invited_by, accepted_user_id, accepted_at, created_at
                FROM hrms.user_invitation
                WHERE tenant_id = ? AND token_hash = ?
                """,
                (rs, rowNum) -> mapInvitation(rs),
                tenantId, tokenHash
        );
        return rows.stream().findFirst();
    }

    public List<InviteSummaryResponse> listInvitationsWithOutbox(long tenantId, int limit, int offset) {
        return jdbcTemplate.query(
                """
                SELECT ui.id, ui.person_id, ui.email, ui.role_code, ui.scope_type, ui.status,
                       ui.expires_at, ui.created_at,
                       COALESCE((
                           SELECT no.status
                           FROM hrms.notification_outbox no
                           WHERE no.tenant_id = ui.tenant_id
                             AND no.event_type = 'USER_INVITATION'
                             AND (no.payload ->> 'invitationId') = ui.id::text
                           ORDER BY no.created_at DESC
                           LIMIT 1
                       ), 'PENDING') AS outbox_status
                FROM hrms.user_invitation ui
                WHERE ui.tenant_id = ?
                ORDER BY ui.created_at DESC, ui.id DESC
                LIMIT ? OFFSET ?
                """,
                (rs, rowNum) -> new InviteSummaryResponse(
                        rs.getLong("id"),
                        (Long) rs.getObject("person_id"),
                        rs.getString("email"),
                        rs.getString("role_code"),
                        rs.getString("scope_type"),
                        rs.getString("status"),
                        rs.getTimestamp("expires_at").toInstant(),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getString("outbox_status")
                ),
                tenantId, limit, offset
        );
    }

    public int updateInvitationTokenForResend(
            long tenantId,
            long invitationId,
            String newTokenHash,
            Instant newExpiresAt,
            Instant now
    ) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.user_invitation
                SET token_hash = ?, expires_at = ?, updated_at = ?
                WHERE tenant_id = ? AND id = ? AND status = 'PENDING'
                """,
                newTokenHash, Timestamp.from(newExpiresAt), Timestamp.from(now), tenantId, invitationId
        );
    }

    public int revokeInvitation(long tenantId, long invitationId, Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.user_invitation
                SET status = 'REVOKED', updated_at = ?
                WHERE tenant_id = ? AND id = ? AND status = 'PENDING'
                """,
                Timestamp.from(now), tenantId, invitationId
        );
    }

    public int markInvitationAccepted(long tenantId, long invitationId, long acceptedUserId, Instant acceptedAt) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.user_invitation
                SET status = 'ACCEPTED', accepted_user_id = ?, accepted_at = ?, updated_at = ?
                WHERE tenant_id = ? AND id = ? AND status = 'PENDING'
                """,
                acceptedUserId, Timestamp.from(acceptedAt), Timestamp.from(acceptedAt), tenantId, invitationId
        );
    }

    public long insertUserAccount(
            long tenantId,
            Long personId,
            String username,
            String email,
            String passwordHash,
            Instant now
    ) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.user_account (
                    tenant_id, person_id, username, email, password_hash,
                    mfa_enabled, status, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, false, 'ACTIVE', ?, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, personId, username, email, passwordHash, Timestamp.from(now), Timestamp.from(now)
        );
        return Objects.requireNonNull(id);
    }

    public void insertRoleAssignment(
            long tenantId,
            long userAccountId,
            String roleCode,
            String scopeType,
            Long scopeCompanyId,
            Long scopeSiteId,
            Long scopeUnitId,
            long createdBy,
            Instant now
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO hrms.role_assignment (
                    tenant_id, user_account_id, role_code, scope_type,
                    scope_company_id, scope_site_id, scope_unit_id,
                    is_active, created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, true, ?, ?, ?, ?)
                """,
                tenantId, userAccountId, roleCode, scopeType,
                scopeCompanyId, scopeSiteId, scopeUnitId,
                Timestamp.from(now), createdBy, Timestamp.from(now), createdBy
        );
    }

    public void invalidateActiveResetTokensForUser(long tenantId, long userAccountId, Instant usedAt) {
        jdbcTemplate.update(
                """
                UPDATE hrms.password_reset_token
                SET used_at = ?
                WHERE tenant_id = ? AND user_account_id = ? AND used_at IS NULL
                """,
                Timestamp.from(usedAt), tenantId, userAccountId
        );
    }

    public long insertPasswordResetToken(
            long tenantId,
            long userAccountId,
            String tokenHash,
            Instant expiresAt,
            String requestIp,
            Instant now
    ) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO hrms.password_reset_token (
                    tenant_id, user_account_id, token_hash, expires_at, request_ip, created_at
                ) VALUES (?, ?, ?, ?, ?::inet, ?)
                RETURNING id
                """,
                Long.class,
                tenantId, userAccountId, tokenHash, Timestamp.from(expiresAt), requestIp, Timestamp.from(now)
        );
        return Objects.requireNonNull(id);
    }

    public Optional<PasswordResetTokenRow> findPasswordResetTokenByHash(long tenantId, String tokenHash) {
        List<PasswordResetTokenRow> rows = jdbcTemplate.query(
                """
                SELECT id, tenant_id, user_account_id, token_hash, expires_at, used_at
                FROM hrms.password_reset_token
                WHERE tenant_id = ? AND token_hash = ?
                """,
                (rs, rowNum) -> new PasswordResetTokenRow(
                        rs.getLong("id"),
                        rs.getLong("tenant_id"),
                        rs.getLong("user_account_id"),
                        rs.getString("token_hash"),
                        rs.getTimestamp("expires_at").toInstant(),
                        rs.getTimestamp("used_at") != null ? rs.getTimestamp("used_at").toInstant() : null
                ),
                tenantId, tokenHash
        );
        return rows.stream().findFirst();
    }

    public int markResetTokenUsed(long tenantId, long tokenId, Instant usedAt) {
        return jdbcTemplate.update(
                """
                UPDATE hrms.password_reset_token
                SET used_at = ?
                WHERE tenant_id = ? AND id = ? AND used_at IS NULL
                """,
                Timestamp.from(usedAt), tenantId, tokenId
        );
    }

    private static UserInvitationRow mapInvitation(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new UserInvitationRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                (Long) rs.getObject("person_id"),
                rs.getString("email"),
                rs.getString("role_code"),
                rs.getString("scope_type"),
                (Long) rs.getObject("scope_company_id"),
                (Long) rs.getObject("scope_site_id"),
                (Long) rs.getObject("scope_unit_id"),
                rs.getString("token_hash"),
                InvitationStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("expires_at").toInstant(),
                rs.getLong("invited_by"),
                (Long) rs.getObject("accepted_user_id"),
                rs.getTimestamp("accepted_at") != null ? rs.getTimestamp("accepted_at").toInstant() : null,
                rs.getTimestamp("created_at").toInstant()
        );
    }
}
