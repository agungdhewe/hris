package hris.hrms.auth.domain;

import java.util.Set;

/**
 * Konstanta peran dan status domain autentikasi & onboarding.
 */
public final class AuthConstants {

    public static final Set<String> MFA_REQUIRED_ROLES = Set.of(
            "HR_ADMIN",
            "PAYROLL_OFFICER",
            "SYSTEM_ADMIN"
    );

    public static final Set<String> ALLOWED_SCOPE_TYPES = Set.of(
            "OWN",
            "DIRECT_REPORTS",
            "UNIT",
            "WORK_COMPANY",
            "EMPLOYER_COMPANY",
            "TENANT"
    );

    private AuthConstants() {
    }

    public static boolean requiresMfa(Iterable<String> roles) {
        for (String role : roles) {
            if (MFA_REQUIRED_ROLES.contains(role)) {
                return true;
            }
        }
        return false;
    }
}
