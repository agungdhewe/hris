package hris.hrms.auth.service;

import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Seeder idempoten khusus profile {@code local}/{@code dev} untuk menyiapkan 8 akun testing
 * seluruh role HRMS di tenant {@code DEMO-CORP} dengan password standar {@code TestingHris27$}
 * dan {@code mfa_enabled = false}.
 */
@Component
@Profile({"local", "dev"})
@ConditionalOnProperty(prefix = "app.dev", name = "seed-test-accounts", havingValue = "true")
public class DevTestAccountsSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevTestAccountsSeeder.class);
    private static final String DEFAULT_TEST_PASSWORD = "TestingHris27$";

    private record SeedAccountSpec(
            String username,
            String email,
            String fullName,
            String employeeCode,
            String roleCode,
            String scopeType,
            Long scopeCompanyId,
            Long scopeUnitId,
            long assignmentCompanyId,
            long assignmentSiteId,
            long assignmentUnitId
    ) {
    }

    private static final List<SeedAccountSpec> SPECS = List.of(
            new SeedAccountSpec("sysadmin", "sysadmin@example.com", "System Admin Demo", "SYS-001", "SYSTEM_ADMIN", "TENANT", null, null, 1L, 1L, 1L),
            new SeedAccountSpec("budi.hr", "budi.hr@example.com", "Budi Santoso (HR)", "HR-001", "HR_ADMIN", "TENANT", null, null, 1L, 1L, 1L),
            new SeedAccountSpec("siti.payroll", "siti.aminah@example.com", "Siti Aminah (Payroll)", "PAY-001", "PAYROLL_OFFICER", "EMPLOYER_COMPANY", 1L, null, 1L, 1L, 2L),
            new SeedAccountSpec("auditor.demo", "auditor.demo@example.com", "Auditor Demo", "AUD-001", "AUDITOR", "TENANT", null, null, 1L, 1L, 1L),
            new SeedAccountSpec("andi.mgr", "andi.wijaya@example.com", "Andi Wijaya (Manager)", "MGR-001", "MANAGER", "UNIT", 1L, 3L, 1L, 1L, 3L),
            new SeedAccountSpec("pic.unit", "pic.unit@example.com", "PIC Unit Tech Demo", "PIC-001", "UNIT_PIC", "UNIT", 1L, 3L, 1L, 1L, 3L),
            new SeedAccountSpec("rina.client", "rina.kusuma@example.com", "Rina Kusuma (Client)", "CLI-001", "CLIENT_SUPERVISOR", "WORK_COMPANY", 2L, null, 2L, 3L, 5L),
            new SeedAccountSpec("dewi.swe", "dewi.lestari@example.com", "Dewi Lestari (Employee)", "EMP-001", "EMPLOYEE", "OWN", null, null, 1L, 1L, 3L)
    );

    private final JdbcTemplate jdbcTemplate;
    private final TenantRlsService tenantRlsService;
    private final PasswordEncoder passwordEncoder;

    public DevTestAccountsSeeder(
            JdbcTemplate jdbcTemplate,
            TenantRlsService tenantRlsService,
            PasswordEncoder passwordEncoder
    ) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
    }

    @Override
    public void run(ApplicationArguments args) {
        List<Long> tenantIds = jdbcTemplate.queryForList(
                "SELECT id FROM hrms.tenant WHERE tenant_code = 'DEMO-CORP' AND is_active = true",
                Long.class
        );
        if (tenantIds.isEmpty()) {
            log.info("DevTestAccountsSeeder skipped: tenant DEMO-CORP not found.");
            return;
        }
        long tenantId = tenantIds.getFirst();
        String encodedPassword = passwordEncoder.encode(DEFAULT_TEST_PASSWORD);

        tenantRlsService.executeInTenantTransaction(tenantId, () -> {
            for (SeedAccountSpec spec : SPECS) {
                seedAccount(tenantId, spec, encodedPassword);
            }
            return null;
        });
        log.info("DevTestAccountsSeeder ensured {} active test accounts for DEMO-CORP (MFA disabled in dev).", SPECS.size());
    }

    private void seedAccount(long tenantId, SeedAccountSpec spec, String encodedPassword) {
        List<Long> existingUserIds = jdbcTemplate.queryForList(
                "SELECT id FROM hrms.user_account WHERE tenant_id = ? AND username = ?",
                Long.class, tenantId, spec.username()
        );

        long userId;
        if (existingUserIds.isEmpty()) {
            long personId = Objects.requireNonNull(jdbcTemplate.queryForObject("""
                    INSERT INTO hrms.person (tenant_id, full_name, personal_email)
                    VALUES (?, ?, ?)
                    RETURNING id
                    """, Long.class, tenantId, spec.fullName(), spec.email()));

            List<Long> payGroupIds = jdbcTemplate.queryForList(
                    "SELECT id FROM hrms.pay_group WHERE tenant_id = ? ORDER BY id LIMIT 1",
                    Long.class, tenantId
            );
            if (!payGroupIds.isEmpty()) {
                long payGroupId = payGroupIds.getFirst();
                long employmentId = Objects.requireNonNull(jdbcTemplate.queryForObject("""
                        INSERT INTO hrms.employment (
                            tenant_id, person_id, employer_company_id, employee_code,
                            employment_type, employment_status, join_date, pay_group_id
                        ) VALUES (?, ?, 1, ?, 'PERMANENT', 'ACTIVE', ?, ?)
                        RETURNING id
                        """, Long.class, tenantId, personId, spec.employeeCode(), Date.valueOf(LocalDate.of(2025, 1, 1)), payGroupId));

                jdbcTemplate.update("""
                        INSERT INTO hrms.assignment (
                            tenant_id, employment_id, work_company_id, site_id, unit_id,
                            is_primary, status, valid_from
                        ) VALUES (?, ?, ?, ?, ?, true, 'ACTIVE', ?)
                        """, tenantId, employmentId, spec.assignmentCompanyId(), spec.assignmentSiteId(),
                        spec.assignmentUnitId(), Date.valueOf(LocalDate.of(2025, 1, 1)));
            }

            userId = Objects.requireNonNull(jdbcTemplate.queryForObject("""
                    INSERT INTO hrms.user_account (
                        tenant_id, person_id, username, email, password_hash,
                        mfa_enabled, mfa_secret_enc, status
                    ) VALUES (?, ?, ?, ?, ?, false, NULL, 'ACTIVE')
                    RETURNING id
                    """, Long.class, tenantId, personId, spec.username(), spec.email(), encodedPassword));
        } else {
            userId = existingUserIds.getFirst();
            jdbcTemplate.update("""
                    UPDATE hrms.user_account
                    SET password_hash = ?, mfa_enabled = false, mfa_secret_enc = NULL,
                        status = 'ACTIVE', updated_at = NOW(), version = version + 1
                    WHERE tenant_id = ? AND id = ?
                    """, encodedPassword, tenantId, userId);
        }

        Integer hasRole = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM hrms.role_assignment
                WHERE tenant_id = ? AND user_account_id = ? AND role_code = ?
                """, Integer.class, tenantId, userId, spec.roleCode());
        if (hasRole == null || hasRole == 0) {
            jdbcTemplate.update("""
                    INSERT INTO hrms.role_assignment (
                        tenant_id, user_account_id, role_code, scope_type, scope_company_id, scope_unit_id, is_active
                    ) VALUES (?, ?, ?, ?, ?, ?, true)
                    """, tenantId, userId, spec.roleCode(), spec.scopeType(), spec.scopeCompanyId(), spec.scopeUnitId());
        } else {
            jdbcTemplate.update("""
                    UPDATE hrms.role_assignment
                    SET scope_type = ?, scope_company_id = ?, scope_unit_id = ?, is_active = true, updated_at = NOW()
                    WHERE tenant_id = ? AND user_account_id = ? AND role_code = ?
                    """, spec.scopeType(), spec.scopeCompanyId(), spec.scopeUnitId(), tenantId, userId, spec.roleCode());
        }
    }
}
