package hris.hrms.wave2;

import hris.hrms.attendance.domain.AttendanceModels.AttendanceLogRow;
import hris.hrms.attendance.dto.AttendanceDtos.*;
import hris.hrms.attendance.repository.AttendanceRepository;
import hris.hrms.attendance.service.*;
import hris.hrms.audit.AuditLogService;
import hris.hrms.audit.PiiMaskingSerializer;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.SessionRegistryService;
import hris.hrms.common.exception.ConflictException;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.employee.dto.EmployeeDtos.CreateEmployeeRequest;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.employee.service.EmployeeService;
import hris.hrms.leave.domain.LeaveModels.LeaveRequestRow;
import hris.hrms.leave.domain.LeaveModels.LeaveTypeRow;
import hris.hrms.leave.dto.LeaveDtos.*;
import hris.hrms.leave.repository.LeaveRepository;
import hris.hrms.leave.service.LeaveService;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateCompanyRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreatePayGroupRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CreateSiteRequest;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UpsertModuleToggleRequest;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.masterpolicy.service.MasterOrgService;
import hris.hrms.masterpolicy.service.MasterPolicyService;
import hris.hrms.masterpolicy.service.ModuleAccessService;
import hris.hrms.masterpolicy.service.PeriodLockChecker;
import hris.hrms.notification.NotificationOutboxService;
import hris.hrms.security.crypto.FieldCryptoProperties;
import hris.hrms.security.crypto.FieldCryptoService;
import hris.hrms.shift.domain.ShiftModels.ShiftRow;
import hris.hrms.shift.dto.ShiftDtos.CreateShiftAssignmentRequest;
import hris.hrms.shift.dto.ShiftDtos.CreateShiftRequest;
import hris.hrms.shift.repository.ShiftRepository;
import hris.hrms.shift.service.ShiftService;
import hris.hrms.tenancy.TenantRlsService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Integration test QA Gelombang 2 (shift, attendance, leave, & ShedLock jobs)
 * pada PostgreSQL 18 asli (Testcontainers) dengan role non-superuser {@code hrms_app}.
 */
@Testcontainers(disabledWithoutDocker = true)
class Wave2IntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
            .withUsername("postgres");

    private static final AtomicReference<Instant> NOW_REF = new AtomicReference<>(Instant.parse("2026-05-10T14:55:00Z"));
    private static final Clock MUTABLE_CLOCK = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return NOW_REF.get(); }
    };

    private static JdbcTemplate appJdbc;
    private static TenantRlsService rlsService;
    private static MasterOrgService orgService;
    private static MasterPolicyService policyService;
    private static EmployeeService employeeService;
    private static ShiftService shiftService;
    private static AttendanceService attendanceService;
    private static LeaveService leaveService;
    private static long tenantId;

    @BeforeAll
    static void setup() throws Exception {
        DriverManagerDataSource adminDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()
        );
        JdbcTemplate adminJdbc = new JdbcTemplate(adminDs);
        adminJdbc.execute("CREATE EXTENSION IF NOT EXISTS btree_gist");

        Flyway.configure()
                .dataSource(adminDs)
                .schemas("hrms", "public")
                .defaultSchema("hrms")
                .locations("filesystem:../shared-db/hrms/migrations")
                .load()
                .migrate();

        adminJdbc.execute("CREATE SCHEMA IF NOT EXISTS ess");
        String bootstrapSql = Files.readString(Path.of("..", "shared-db", "bootstrap-roles.sql"))
                .replace(":\"db_name\"", "\"" + POSTGRES.getDatabaseName() + "\"")
                .replace(":'hrms_migrator_password'", "'test_hrms_mig'")
                .replace(":'ess_migrator_password'", "'test_ess_mig'")
                .replace(":'hrms_app_password'", "'test_hrms_pw'")
                .replace(":'ess_app_password'", "'test_ess_pw'");
        adminJdbc.execute(bootstrapSql);

        tenantId = adminJdbc.queryForObject(
                "INSERT INTO hrms.tenant (tenant_code, name) VALUES ('TENANT_W2', 'PT Gelombang Dua') RETURNING id", Long.class);

        DriverManagerDataSource appDs = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), "hrms_app", "test_hrms_pw"
        );
        appJdbc = new JdbcTemplate(appDs);
        rlsService = new TenantRlsService(appJdbc, new TransactionTemplate(new JdbcTransactionManager(appDs)));
        ObjectMapper objectMapper = new ObjectMapper();
        PiiMaskingSerializer serializer = new PiiMaskingSerializer(objectMapper);
        PeriodLockChecker noLock = (t, c, d) -> false;

        IdempotencyService idempotency = new IdempotencyService(appJdbc, MUTABLE_CLOCK);
        AuditLogService audit = new AuditLogService(appJdbc, serializer);
        NotificationOutboxService outbox = new NotificationOutboxService(appJdbc, serializer);
        MasterPolicyRepository mpRepo = new MasterPolicyRepository(appJdbc);
        ModuleAccessService moduleAccess = new ModuleAccessService(mpRepo, rlsService);
        orgService = new MasterOrgService(mpRepo, rlsService, idempotency, audit, noLock, objectMapper, MUTABLE_CLOCK);
        policyService = new MasterPolicyService(mpRepo, moduleAccess, rlsService, idempotency, audit, noLock, objectMapper, MUTABLE_CLOCK);

        String aesKey = Base64.getEncoder().encodeToString("12345678901234567890123456789012".getBytes());
        String biKey = Base64.getEncoder().encodeToString("blind-index-key-32-bytes-long-12".getBytes());
        FieldCryptoService crypto = new FieldCryptoService(new FieldCryptoProperties(
                true, "v1", Map.of("v1", aesKey), "v1", Map.of("v1", biKey),
                false, false, "http://localhost:9000", "ap-southeast-1", "hris-private-docs", "", ""
        ), appJdbc);

        EmployeeRepository empRepo = new EmployeeRepository(appJdbc);
        employeeService = new EmployeeService(
                empRepo, rlsService, crypto, idempotency, audit, moduleAccess, noLock, mock(SessionRegistryService.class), objectMapper, MUTABLE_CLOCK
        );

        ShiftRepository shiftRepo = new ShiftRepository(appJdbc);
        shiftService = new ShiftService(shiftRepo, rlsService, moduleAccess, noLock, idempotency, audit, objectMapper, MUTABLE_CLOCK);

        AttendanceRepository attRepo = new AttendanceRepository(appJdbc);
        attendanceService = new AttendanceService(
                attRepo, shiftRepo, empRepo, rlsService, moduleAccess, noLock, idempotency, audit,
                List.of(new GeofenceAttendanceValidator(attRepo), new QrAttendanceValidator(attRepo), new FreeAttendanceValidator()),
                objectMapper, MUTABLE_CLOCK
        );

        LeaveRepository leaveRepo = new LeaveRepository(appJdbc);
        leaveService = new LeaveService(
                leaveRepo, rlsService, moduleAccess, noLock, idempotency, audit, outbox, objectMapper, MUTABLE_CLOCK
        );
    }

    @Test
    void shouldVerifyShiftAttendanceAndLeaveEndToEndWithMutableClock() {
        HrisSessionPrincipal sysAdmin = new HrisSessionPrincipal(1L, tenantId, "TENANT_W2", "sys", List.of("SYSTEM_ADMIN"), true, false);
        HrisSessionPrincipal hrAdmin = new HrisSessionPrincipal(2L, tenantId, "TENANT_W2", "hr", List.of("HR_ADMIN"), true, false);

        var comp = orgService.createCompany(sysAdmin, new CreateCompanyRequest("PT_W2", "PT W2", "INTERNAL"), UUID.randomUUID(), "127.0.0.1", "JUnit");
        var site = orgService.createSite(sysAdmin, new CreateSiteRequest(comp.id(), null, "HO", "Jakarta", "Jakarta", null, "Asia/Jakarta", true), UUID.randomUUID(), "127.0.0.1", "JUnit");
        var pg = policyService.createPayGroup(sysAdmin, new CreatePayGroupRequest(comp.id(), "PG_W2", "Monthly", "MONTHLY", 20, 25, "PREVIOUS_WORKDAY"), UUID.randomUUID(), "127.0.0.1", "JUnit");

        var emp = employeeService.createEmployee(hrAdmin, new CreateEmployeeRequest(
                "Andi Operasional", null, null, null, null, null, "3171010101900111", null, null, null, null,
                comp.id(), "EMP_W2", "PERMANENT", LocalDate.of(2026, 1, 1), null,
                pg.id(), "TER_A", "GROSS", "TK/0", "BCA", "Andi", "888777666",
                comp.id(), site.id(), null, null, null, false
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");

        // Buat 3 user approver (A, B, C) untuk uji delegasi non-transitif
        long[] userIds = rlsService.executeInTenantTransaction(tenantId, () -> new long[]{
                appJdbc.queryForObject("INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status) VALUES (?, 'mgr_a', 'a@w2.test', '$argon2id$x', 'ACTIVE') RETURNING id", Long.class, tenantId),
                appJdbc.queryForObject("INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status) VALUES (?, 'mgr_b', 'b@w2.test', '$argon2id$x', 'ACTIVE') RETURNING id", Long.class, tenantId),
                appJdbc.queryForObject("INSERT INTO hrms.user_account (tenant_id, username, email, password_hash, status) VALUES (?, 'mgr_c', 'c@w2.test', '$argon2id$x', 'ACTIVE') RETURNING id", Long.class, tenantId)
        });
        HrisSessionPrincipal mgrA = new HrisSessionPrincipal(userIds[0], tenantId, "TENANT_W2", "mgr_a", List.of("EMPLOYEE"), true, false);
        HrisSessionPrincipal mgrB = new HrisSessionPrincipal(userIds[1], tenantId, "TENANT_W2", "mgr_b", List.of("EMPLOYEE"), true, false);
        HrisSessionPrincipal mgrC = new HrisSessionPrincipal(userIds[2], tenantId, "TENANT_W2", "mgr_c", List.of("EMPLOYEE"), true, false);

        // === 1. SHIFT (2.2) ===
        // TC-SHF-P01: Shift Malam 22:00 - 06:00 (lintas hari) + DEDUCT_EXCESS break 60 mnt
        ShiftRow nightShift = shiftService.createShift(hrAdmin, new CreateShiftRequest(
                comp.id(), "NIGHT", "Shift Malam", LocalTime.of(22, 0), LocalTime.of(6, 0),
                false, 60, null, null, "DEDUCT_EXCESS", "EXCESS_ONLY", 120, 240, 10, 0
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertTrue(nightShift.crossDay());

        ShiftRow dawnShift = shiftService.createShift(hrAdmin, new CreateShiftRequest(
                comp.id(), "DAWN", "Shift Subuh", LocalTime.of(5, 0), LocalTime.of(13, 0),
                false, 60, null, null, "NONE", "FULL", 60, 60, 10, 0
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");

        // TC-SHF-N01: Durasi bersih <= 0 ditolak
        assertThrows(IllegalArgumentException.class, () -> shiftService.createShift(hrAdmin, new CreateShiftRequest(
                comp.id(), "BAD", "Bad", LocalTime.of(8, 0), LocalTime.of(12, 0),
                false, 240, null, null, "NONE", "FULL", null, null, null, null
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // Assign shift malam tgl 10 Mei
        shiftService.assignShift(hrAdmin, new CreateShiftAssignmentRequest(
                emp.employmentId(), site.id(), LocalDate.of(2026, 5, 10), nightShift.id(), false, "MANUAL"
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");

        // TC-SHF-N02: Overlap shift lintas hari 10 Mei (22:00-06:00) vs shift subuh 11 Mei (05:00-13:00) ditolak 409
        assertThrows(ConflictException.class, () -> shiftService.assignShift(hrAdmin, new CreateShiftAssignmentRequest(
                emp.employmentId(), site.id(), LocalDate.of(2026, 5, 11), dawnShift.id(), false, "MANUAL"
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // === 2. ATTENDANCE (2.3) ===
        attendanceService.createGeofence(hrAdmin, new CreateGeofenceRequest(
                site.id(), new BigDecimal("-6.200000"), new BigDecimal("106.816666"), 100
        ), UUID.randomUUID());

        // TC-ATT-N01: Di luar radius geofence ditolak
        assertThrows(IllegalArgumentException.class, () -> attendanceService.punch(hrAdmin, new PunchRequest(
                emp.employmentId(), site.id(), "IN", "GEOFENCE", null,
                new BigDecimal("-6.250000"), new BigDecimal("106.816666"), new BigDecimal("10.0"),
                null, null, null, null
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // TC-ATT-P01: IN tgl 10 Mei 21:55 WIB (= 14:55 UTC)
        NOW_REF.set(Instant.parse("2026-05-10T14:55:00Z"));
        AttendanceLogRow inLog = attendanceService.punch(hrAdmin, new PunchRequest(
                emp.employmentId(), site.id(), "IN", "GEOFENCE", null,
                new BigDecimal("-6.200000"), new BigDecimal("106.816666"), new BigDecimal("10.0"),
                null, null, null, null
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals(LocalDate.of(2026, 5, 10), inLog.shiftWorkDate());

        // TC-ATT-E05: Double tap < 60 dtk ditolak 409
        NOW_REF.set(Instant.parse("2026-05-10T14:55:10Z"));
        assertThrows(ConflictException.class, () -> attendanceService.punch(hrAdmin, new PunchRequest(
                emp.employmentId(), site.id(), "IN", "GEOFENCE", null,
                new BigDecimal("-6.200000"), new BigDecimal("106.816666"), new BigDecimal("10.0"),
                null, null, null, null
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // TC-ATT-P05 & E03: BREAK_OUT 23:45 WIB -> BREAK_IN 01:05 WIB (80 mnt -> excess 20 mnt!)
        NOW_REF.set(Instant.parse("2026-05-10T16:45:00Z"));
        attendanceService.punchBreak(hrAdmin, new BreakPunchRequest(emp.employmentId(), "BREAK_OUT"), UUID.randomUUID());
        NOW_REF.set(Instant.parse("2026-05-10T18:05:00Z"));
        attendanceService.punchBreak(hrAdmin, new BreakPunchRequest(emp.employmentId(), "BREAK_IN"), UUID.randomUUID());

        // TC-ATT-P04: Scan QR Dinamis saat OUT 06:05 WIB (11 Mei 2026 = 23:05 UTC tgl 10)
        NOW_REF.set(Instant.parse("2026-05-10T23:05:00Z"));
        long devId = attendanceService.registerQrDevice(hrAdmin, new RegisterQrDeviceRequest(site.id(), "KIOSK_1", 15), UUID.randomUUID());
        String qrToken = attendanceService.getKioskToken(hrAdmin, devId).qrToken();
        AttendanceLogRow outLog = attendanceService.punch(hrAdmin, new PunchRequest(
                emp.employmentId(), site.id(), "OUT", "QR", null,
                null, null, null, qrToken, null, null, null
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertEquals(LocalDate.of(2026, 5, 10), outLog.shiftWorkDate());
        assertEquals("OUT", outLog.suggestedDirection());

        var summaries = attendanceService.listSummaries(hrAdmin, LocalDate.of(2026, 5, 10), LocalDate.of(2026, 5, 10), 0, 10);
        assertEquals(1, summaries.size());
        assertEquals(20, summaries.getFirst().excessBreakMinutes());

        // TC-ATT-N02: QR device revoked ditolak
        attendanceService.revokeQrDevice(hrAdmin, devId, UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertThrows(AccessDeniedException.class, () -> attendanceService.punch(hrAdmin, new PunchRequest(
                emp.employmentId(), site.id(), "IN", "QR", null,
                null, null, null, qrToken, null, null, null
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // TC-ATT-P07 & N04: Overtime WORKFLOW + UPLOAD hybrid conflict ditolak 409
        attendanceService.submitOvertime(hrAdmin, new SubmitOvertimeRequest(
                emp.employmentId(), LocalDate.of(2026, 5, 10), null, null, 120, "WORKFLOW", "Lembur malam", null
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertThrows(ConflictException.class, () -> attendanceService.submitOvertime(hrAdmin, new SubmitOvertimeRequest(
                emp.employmentId(), LocalDate.of(2026, 5, 10), null, null, 60, "UPLOAD", "Import rekap", null
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // === 3. LEAVE & WORKFLOW (2.4 & 2.5) ===
        LeaveTypeRow annualLeave = leaveService.createLeaveType(hrAdmin, new CreateLeaveTypeRequest(
                comp.id(), "ANNUAL", "Cuti Tahunan", "QUOTA_PAID", "LUMP_SUM",
                new BigDecimal("12.00"), new BigDecimal("5.00"), 3, true, "BY_SHIFT_SCHEDULE",
                true, new BigDecimal("3.00"), false, false, null, null, 1
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");

        leaveService.grantOrAccrueBalance(hrAdmin, new GrantLeaveBalanceRequest(
                emp.employmentId(), annualLeave.id(), 2026, new BigDecimal("1.00"), "Saldo awal"
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");

        // TC-LV-P04 & N02: Cuti advance 3 hari (saldo 1 -> -2, lolos dengan badge ADVANCE_LEAVE); 5 hari ditolak
        assertThrows(IllegalArgumentException.class, () -> leaveService.submitLeaveRequest(hrAdmin, new SubmitLeaveRequest(
                emp.employmentId(), annualLeave.id(), "FULL_DAY",
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 5), null, null,
                new BigDecimal("5.00"), "Terlalu panjang", null, List.of(userIds[0])
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        LeaveRequestRow advReq = leaveService.submitLeaveRequest(hrAdmin, new SubmitLeaveRequest(
                emp.employmentId(), annualLeave.id(), "FULL_DAY",
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 3), null, null,
                new BigDecimal("3.00"), "Cuti advance", null, List.of(userIds[0])
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertTrue(advReq.advanceLeave());

        // TC-LV-E03: Non-transitive delegation (A -> B, B -> C; C TIDAK mewarisi antrian A)
        leaveService.createDelegation(mgrA, new CreateDelegationRequest(
                userIds[0], userIds[1], List.of("LEAVE_REQUEST"), LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 20)
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        leaveService.createDelegation(mgrB, new CreateDelegationRequest(
                userIds[1], userIds[2], List.of("LEAVE_REQUEST"), LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 20)
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertThrows(AccessDeniedException.class, () -> leaveService.processApproval(
                mgrC, advReq.id(), new ApprovalActionRequest("APPROVE", null), UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));

        // TC-LV-N06 & P05 & E02: REQUEST_REVISION tanpa alasan ditolak; dengan alasan -> NEED_REVISION -> EXPIRED via ShedLock
        assertThrows(IllegalArgumentException.class, () -> leaveService.processApproval(
                mgrB, advReq.id(), new ApprovalActionRequest("REQUEST_REVISION", "  "), UUID.randomUUID(), "127.0.0.1", "JUnit"
        ));
        LeaveRequestRow revised = leaveService.processApproval(
                mgrB, advReq.id(), new ApprovalActionRequest("REQUEST_REVISION", "Lengkapi catatan"), UUID.randomUUID(), "127.0.0.1", "JUnit"
        );
        assertEquals("NEED_REVISION", revised.status());

        // Majukan Clock 4 hari -> ShedLock sweep mengubah NEED_REVISION menjadi EXPIRED dan melepas reserved
        Instant fourDaysLater = NOW_REF.get().plusSeconds(4 * 86400L);
        int swept = rlsService.executeInTenantTransaction(tenantId, () -> leaveService.expireOverdueRevisionsForTenant(tenantId, fourDaysLater));
        assertTrue(swept >= 1);

        // TC-LV-P03 & N04: Matriks kompatibilitas P-04 (LATE_IN + EARLY_OUT boleh; duplikat LATE_IN ditolak)
        leaveService.submitLeaveRequest(hrAdmin, new SubmitLeaveRequest(
                emp.employmentId(), annualLeave.id(), "LATE_IN",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 1), LocalTime.of(8, 0), LocalTime.of(9, 0),
                new BigDecimal("0.25"), "Telat pagi", null, List.of(userIds[0])
        ), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertThrows(ConflictException.class, () -> leaveService.submitLeaveRequest(hrAdmin, new SubmitLeaveRequest(
                emp.employmentId(), annualLeave.id(), "LATE_IN",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 1), LocalTime.of(9, 0), LocalTime.of(10, 0),
                new BigDecimal("0.25"), "Telat lagi", null, List.of(userIds[0])
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));
        assertDoesNotThrow(() -> leaveService.submitLeaveRequest(hrAdmin, new SubmitLeaveRequest(
                emp.employmentId(), annualLeave.id(), "EARLY_OUT",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 1), LocalTime.of(16, 0), LocalTime.of(17, 0),
                new BigDecimal("0.25"), "Pulang cepat", null, List.of(userIds[0])
        ), UUID.randomUUID(), "127.0.0.1", "JUnit"));

        // TC-SHF-R04: Mode Payroll Only menonaktifkan endpoint shift
        policyService.upsertModuleToggle(sysAdmin, new UpsertModuleToggleRequest(null, "shift", false), UUID.randomUUID(), "127.0.0.1", "JUnit");
        assertThrows(AccessDeniedException.class, () -> shiftService.listShifts(hrAdmin, 0, 10));
    }
}
