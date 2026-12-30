package hris.hrms.auth.service;

import hris.hrms.auth.domain.AuthConstants;
import hris.hrms.config.HrisAppProperties;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Validator kebijakan strong password (BR-AUTH-04):
 * minimal 8 karakter untuk role standar, minimal 12 karakter untuk role berprivilese tinggi
 * ({@code HR_ADMIN}, {@code PAYROLL_OFFICER}, {@code SYSTEM_ADMIN}),
 * huruf kecil, huruf besar, angka, simbol, dan tanpa spasi.
 */
@Component
public class PasswordPolicyValidator {

    private final int minLength;
    private final int privilegedMinLength;

    public PasswordPolicyValidator(HrisAppProperties properties) {
        HrisAppProperties.PasswordProperties passwordProps = Objects.requireNonNull(properties).security().password();
        this.minLength = passwordProps.minLength();
        this.privilegedMinLength = passwordProps.privilegedMinLength();
    }

    public void validate(String rawPassword) {
        validateForRoles(rawPassword, List.of());
    }

    public void validateForRoles(String rawPassword, Collection<String> roles) {
        int requiredLength = (roles != null && AuthConstants.requiresMfa(roles))
                ? privilegedMinLength
                : minLength;

        if (rawPassword == null || rawPassword.length() < requiredLength) {
            throw new IllegalArgumentException("Password minimal " + requiredLength + " karakter.");
        }

        boolean hasLower = false;
        boolean hasUpper = false;
        boolean hasDigit = false;
        boolean hasSymbol = false;

        for (int i = 0; i < rawPassword.length(); i++) {
            char ch = rawPassword.charAt(i);
            if (Character.isWhitespace(ch)) {
                throw new IllegalArgumentException("Password tidak boleh mengandung spasi.");
            }
            if (Character.isLowerCase(ch)) {
                hasLower = true;
            } else if (Character.isUpperCase(ch)) {
                hasUpper = true;
            } else if (Character.isDigit(ch)) {
                hasDigit = true;
            } else {
                hasSymbol = true;
            }
        }

        if (!hasLower || !hasUpper || !hasDigit || !hasSymbol) {
            throw new IllegalArgumentException(
                    "Password wajib mengandung huruf kecil, huruf besar, angka, dan simbol."
            );
        }
    }
}
