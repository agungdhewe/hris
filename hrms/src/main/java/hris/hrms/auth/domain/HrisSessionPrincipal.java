package hris.hrms.auth.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.Objects;

/**
 * Principal sesi pengguna yang disimpan dalam stateful Redis session.
 */
public record HrisSessionPrincipal(
        long userId,
        long tenantId,
        String tenantCode,
        String username,
        List<String> roles,
        boolean mfaVerified,
        boolean mfaEnrollmentRequired
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public HrisSessionPrincipal {
        Objects.requireNonNull(tenantCode, "tenantCode must not be null");
        Objects.requireNonNull(username, "username must not be null");
        roles = roles != null ? List.copyOf(roles) : List.of();
    }

    public boolean isFullyAuthenticated() {
        return mfaVerified && !mfaEnrollmentRequired;
    }

    public HrisSessionPrincipal withMfaCompleted() {
        return new HrisSessionPrincipal(userId, tenantId, tenantCode, username, roles, true, false);
    }
}
