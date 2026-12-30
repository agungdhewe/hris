package hris.hrms.auth.service;

import hris.hrms.config.HrisAppProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordPolicyValidatorTest {

    private final PasswordPolicyValidator validator = new PasswordPolicyValidator(
            new HrisAppProperties(null, null)
    );

    @Test
    void shouldAcceptStrongPasswordForStandardAndPrivilegedRoles() {
        assertDoesNotThrow(() -> validator.validate("Abc123!@"));
        assertDoesNotThrow(() -> validator.validateForRoles("StrongPass1!", List.of("PAYROLL_OFFICER")));
        assertDoesNotThrow(() -> validator.validateForRoles("SysAdmin#123", List.of("SYSTEM_ADMIN")));
    }

    @Test
    void shouldRequireTwelveCharsForPrivilegedRoles() {
        // 8 chars valid untuk EMPLOYEE, ditolak untuk role berprivilese tinggi
        assertDoesNotThrow(() -> validator.validateForRoles("Abc123!@", List.of("EMPLOYEE")));
        assertThrows(IllegalArgumentException.class,
                () -> validator.validateForRoles("Abc123!@", List.of("HR_ADMIN")));
        assertThrows(IllegalArgumentException.class,
                () -> validator.validateForRoles("Abc123!@", List.of("PAYROLL_OFFICER")));
        assertThrows(IllegalArgumentException.class,
                () -> validator.validateForRoles("Abc123!@", List.of("SYSTEM_ADMIN")));
    }

    @Test
    void shouldRejectWeakOrWhitespacePasswords() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate("abc12345"));
        assertThrows(IllegalArgumentException.class, () -> validator.validate("Abcdefgh"));
        assertThrows(IllegalArgumentException.class, () -> validator.validate("Abc123! "));
        assertThrows(IllegalArgumentException.class, () -> validator.validate("Ab1!"));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(null));
    }
}
