package hris.hrms.profile.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Repository
public class ProfileRepository {

    private final JdbcTemplate jdbcTemplate;

    public ProfileRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public record UserProfileAccount(
            long userId,
            Long personId,
            String username,
            String fullName,
            String email,
            String passwordHash
    ) {
    }

    public record ProfilePhotoRow(
            long documentId,
            String storageKey,
            String mimeType,
            String originalFilename,
            String scanStatus
    ) {
    }

    public Optional<UserProfileAccount> findUserAccount(long tenantId, long userId) {
        List<UserProfileAccount> rows = jdbcTemplate.query("""
                SELECT ua.id AS user_id, ua.person_id, ua.username,
                       COALESCE(p.full_name, ua.username) AS full_name,
                       ua.email, ua.password_hash
                FROM hrms.user_account ua
                LEFT JOIN hrms.person p ON p.id = ua.person_id AND p.tenant_id = ua.tenant_id
                WHERE ua.tenant_id = ? AND ua.id = ?
                """, (rs, i) -> new UserProfileAccount(
                rs.getLong("user_id"),
                rs.getObject("person_id", Long.class),
                rs.getString("username"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("password_hash")
        ), tenantId, userId);
        return rows.stream().findFirst();
    }

    public long ensurePersonForUser(long tenantId, long userId, String fullName, String email) {
        Long existingPersonId = jdbcTemplate.queryForObject(
                "SELECT person_id FROM hrms.user_account WHERE tenant_id = ? AND id = ?",
                Long.class, tenantId, userId
        );
        if (existingPersonId != null) {
            return existingPersonId;
        }
        long personId = Objects.requireNonNull(jdbcTemplate.queryForObject("""
                INSERT INTO hrms.person (tenant_id, full_name, personal_email)
                VALUES (?, ?, ?)
                RETURNING id
                """, Long.class, tenantId, fullName, email));
        jdbcTemplate.update(
                "UPDATE hrms.user_account SET person_id = ?, updated_at = NOW() WHERE tenant_id = ? AND id = ?",
                personId, tenantId, userId
        );
        return personId;
    }

    public Optional<ProfilePhotoRow> findLatestProfilePhoto(long tenantId, long personId) {
        List<ProfilePhotoRow> rows = jdbcTemplate.query("""
                SELECT id, storage_key, mime_type, original_filename, scan_status
                FROM hrms.person_document
                WHERE tenant_id = ? AND person_id = ? AND doc_category = 'PROFILE_PHOTO' AND deleted_at IS NULL
                ORDER BY id DESC
                LIMIT 1
                """, (rs, i) -> new ProfilePhotoRow(
                rs.getLong("id"),
                rs.getString("storage_key"),
                rs.getString("mime_type"),
                rs.getString("original_filename"),
                rs.getString("scan_status")
        ), tenantId, personId);
        return rows.stream().findFirst();
    }

    public void softDeleteExistingProfilePhotos(long tenantId, long personId, long actorId, Instant now) {
        jdbcTemplate.update("""
                UPDATE hrms.person_document
                SET deleted_at = ?, deleted_by = ?, delete_reason = 'REPLACED', updated_at = ?, updated_by = ?
                WHERE tenant_id = ? AND person_id = ? AND doc_category = 'PROFILE_PHOTO' AND deleted_at IS NULL
                """, Timestamp.from(now), actorId, Timestamp.from(now), actorId, tenantId, personId);
    }
}
