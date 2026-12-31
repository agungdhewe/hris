package hris.hrms.rbac.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditEventRequest.ActorType;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.common.idempotency.IdempotencyService.IdempotencyResult;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.rbac.dto.RbacDtos.*;
import hris.hrms.rbac.repository.MenuPermissionRepository;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Layanan otorisasi menu dinamis ({@code app_menu} + {@code role_menu_permission})
 * dengan cache ringan per tenant, guardrail anti-lockout {@code roleAccess},
 * dan guardrail keamanan sistem.
 */
@Service
public class MenuPermissionService {

    public static final List<String> ALL_ROLES = List.of(
            "SYSTEM_ADMIN",
            "HR_ADMIN",
            "PAYROLL_OFFICER",
            "AUDITOR",
            "MANAGER",
            "UNIT_PIC",
            "CLIENT_SUPERVISOR",
            "EMPLOYEE"
    );

    private static final MenuPermissionFlags FULL = new MenuPermissionFlags(true, true, true, true, true);
    private static final MenuPermissionFlags CRUD = new MenuPermissionFlags(true, true, true, true, false);
    private static final MenuPermissionFlags READ_ONLY = new MenuPermissionFlags(true, false, false, false, false);
    private static final MenuPermissionFlags NONE = new MenuPermissionFlags(false, false, false, false, false);

    private final MenuPermissionRepository repository;
    private final TenantRlsService tenantRlsService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    private final ConcurrentHashMap<Long, Map<String, Map<String, MenuPermissionFlags>>> cacheByTenant = new ConcurrentHashMap<>();

    public MenuPermissionService(
            MenuPermissionRepository repository,
            TenantRlsService tenantRlsService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            ObjectMapper objectMapper
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    /**
     * Memeriksa apakah aktor memiliki hak akses untuk {@code action} pada {@code menuCode} berdasarkan
     * matriks role dinamis per tenant; melempar {@link AccessDeniedException} jika ditolak.
     *
     * @param actor    principal sesi pengguna aktif
     * @param menuCode kode unik menu (mis. {@code company}, {@code site}, {@code orgUnit}, {@code roleAccess})
     * @param action   aksi yang diminta ({@code READ}/{@code CREATE}/{@code UPDATE}/{@code DELETE}/{@code APPROVE})
     * @throws AccessDeniedException jika aktor null atau tidak memiliki izin pada menu tersebut
     */
    public void require(HrisSessionPrincipal actor, String menuCode, MenuAction action) {
        if (actor == null) {
            throw new AccessDeniedException("Autentikasi diperlukan.");
        }
        Map<String, MenuPermissionFlags> effective = getEffectiveMenuPermissions(actor.tenantId(), actor.roles());
        MenuPermissionFlags flags = effective.getOrDefault(menuCode, NONE);
        if (!flags.allows(action)) {
            throw new AccessDeniedException("Akses " + action + " pada menu '" + menuCode + "' ditolak.");
        }
    }

    /**
     * Menghitung gabungan izin efektif per menu untuk daftar role milik user (union OR lintas role).
     *
     * @param tenantId ID tenant aktif
     * @param roles    daftar kode role user
     * @return peta {@code menuCode -> MenuPermissionFlags} untuk kebutuhan enforcement &amp; render sidebar UI
     */
    public Map<String, MenuPermissionFlags> getEffectiveMenuPermissions(long tenantId, List<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return Map.of();
        }
        Map<String, Map<String, MenuPermissionFlags>> tenantMatrix = getOrLoadTenantMatrix(tenantId);
        List<AppMenuRow> menus = repository.listActiveMenus();
        Map<String, MenuPermissionFlags> combined = new LinkedHashMap<>();

        for (AppMenuRow menu : menus) {
            boolean r = false, c = false, u = false, d = false, a = false;
            for (String role : roles) {
                MenuPermissionFlags f = resolveRoleMenuFlags(tenantMatrix, role, menu.menuCode());
                r |= f.canRead();
                c |= f.canCreate();
                u |= f.canUpdate();
                d |= f.canDelete();
                a |= f.canApprove();
            }
            combined.put(menu.menuCode(), new MenuPermissionFlags(r, c, u, d, a));
        }
        return combined;
    }

    /**
     * Mengambil matriks lengkap menu vs seluruh role untuk halaman manajemen hak akses {@code SYSTEM_ADMIN}.
     *
     * @param actor pengguna {@code SYSTEM_ADMIN}
     * @return daftar menu aktif, daftar role, dan matriks permission tenant aktif
     * @throws AccessDeniedException jika aktor bukan {@code SYSTEM_ADMIN}
     */
    public RolePermissionMatrixResponse getAdminMatrix(HrisSessionPrincipal actor) {
        requireSystemAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            List<AppMenuRow> menus = repository.listActiveMenus();
            Map<String, Map<String, MenuPermissionFlags>> tenantMatrix = getOrLoadTenantMatrix(actor.tenantId());
            List<RoleMenuPermissionRow> rows = new ArrayList<>();
            for (String role : ALL_ROLES) {
                for (AppMenuRow menu : menus) {
                    MenuPermissionFlags f = resolveRoleMenuFlags(tenantMatrix, role, menu.menuCode());
                    rows.add(new RoleMenuPermissionRow(
                            role, menu.menuCode(),
                            f.canRead(), f.canCreate(), f.canUpdate(), f.canDelete(), f.canApprove()
                    ));
                }
            }
            return new RolePermissionMatrixResponse(menus, ALL_ROLES, rows);
        });
    }

    /**
     * Memperbarui matriks hak akses menu dinamis secara batch dengan guardrail anti-lockout {@code roleAccess},
     * penguncian menu {@code is_system_only} khusus {@code SYSTEM_ADMIN}, invalidasi cache tenant, dan audit log.
     *
     * @param actor          pengguna {@code SYSTEM_ADMIN}
     * @param request        daftar perubahan permission role per menu
     * @param idempotencyKey kunci idempotensi mutasi
     * @param ipAddress      IP klien
     * @param userAgent      User-Agent klien
     * @return matriks permission terbaru setelah disimpan
     * @throws IllegalArgumentException jika mencoba mencabut izin {@code SYSTEM_ADMIN} pada {@code roleAccess} atau membuka menu {@code is_system_only} ke role lain
     */
    public RolePermissionMatrixResponse updateAdminMatrix(
            HrisSessionPrincipal actor,
            UpdateRolePermissionsRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        requireSystemAdmin(actor);
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            List<AppMenuRow> menus = repository.listActiveMenus();
            Set<String> validMenuCodes = menus.stream().map(AppMenuRow::menuCode).collect(java.util.stream.Collectors.toSet());
            Set<String> systemOnlyMenus = menus.stream()
                    .filter(AppMenuRow::isSystemOnly)
                    .map(AppMenuRow::menuCode)
                    .collect(java.util.stream.Collectors.toSet());

            for (RoleMenuPermissionInput item : request.permissions()) {
                String role = item.roleCode().trim().toUpperCase();
                String menu = item.menuCode().trim();
                if (!ALL_ROLES.contains(role)) {
                    throw new IllegalArgumentException("Role tidak dikenal: " + role);
                }
                if (!validMenuCodes.contains(menu)) {
                    throw new IllegalArgumentException("Menu tidak dikenal: " + menu);
                }
                // Guardrail anti-lockout: SYSTEM_ADMIN wajib tetap punya can_read & can_update di roleAccess
                if ("SYSTEM_ADMIN".equals(role) && "roleAccess".equals(menu) && (!item.canRead() || !item.canUpdate())) {
                    throw new IllegalArgumentException(
                            "Guardrail anti-lockout: SYSTEM_ADMIN tidak boleh mencabut can_read atau can_update pada menu roleAccess.");
                }
                // Guardrail keamanan: menu system-only (roleAccess) tetap dikunci untuk SYSTEM_ADMIN
                if (systemOnlyMenus.contains(menu) && !"SYSTEM_ADMIN".equals(role)
                        && (item.canRead() || item.canCreate() || item.canUpdate() || item.canDelete() || item.canApprove())) {
                    throw new IllegalArgumentException(
                            "Menu '" + menu + "' bersifat system-only dan hanya boleh diakses SYSTEM_ADMIN.");
                }
            }

            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "PUT /api/v1/admin/role-permissions",
                    toJson(request),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        for (RoleMenuPermissionInput item : request.permissions()) {
                            repository.upsertPermission(
                                    actor.tenantId(),
                                    item.roleCode().trim().toUpperCase(),
                                    item.menuCode().trim(),
                                    item.canRead(),
                                    item.canCreate(),
                                    item.canUpdate(),
                                    item.canDelete(),
                                    item.canApprove(),
                                    actor.userId()
                            );
                        }
                        invalidateCache(actor.tenantId());
                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), null, ActorType.USER, actor.userId(),
                                "SYSTEM_ADMIN", null, "ROLE_PERMISSIONS_UPDATED",
                                "role_menu_permission", String.valueOf(actor.tenantId()),
                                null, Map.of("updatedCount", request.permissions().size()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        RolePermissionMatrixResponse updated = getAdminMatrix(actor);
                        return new IdempotencyResult(200, toJson(updated), false);
                    }
            );
            return fromJson(result.responseBodyJson(), RolePermissionMatrixResponse.class);
        });
    }

    public void invalidateCache(long tenantId) {
        cacheByTenant.remove(tenantId);
    }

    private Map<String, Map<String, MenuPermissionFlags>> getOrLoadTenantMatrix(long tenantId) {
        return cacheByTenant.computeIfAbsent(tenantId, tid -> tenantRlsService.executeInTenantTransaction(tid, () -> {
            List<RoleMenuPermissionRow> rows = repository.listPermissionsForTenant(tid);
            Map<String, Map<String, MenuPermissionFlags>> matrix = new ConcurrentHashMap<>();
            for (RoleMenuPermissionRow row : rows) {
                matrix.computeIfAbsent(row.roleCode(), k -> new ConcurrentHashMap<>())
                        .put(row.menuCode(), new MenuPermissionFlags(
                                row.canRead(), row.canCreate(), row.canUpdate(), row.canDelete(), row.canApprove()));
            }
            return matrix;
        }));
    }

    private static MenuPermissionFlags resolveRoleMenuFlags(
            Map<String, Map<String, MenuPermissionFlags>> tenantMatrix,
            String roleCode,
            String menuCode
    ) {
        Map<String, MenuPermissionFlags> roleMap = tenantMatrix.get(roleCode);
        if (roleMap != null && roleMap.containsKey(menuCode)) {
            return roleMap.get(menuCode);
        }
        return defaultPermission(roleCode, menuCode);
    }

    /**
     * Fallback default sesuai {@code docs/hrms/menu-matrix.md} & {@code V8__org_menus_and_dynamic_rbac.sql}.
     */
    static MenuPermissionFlags defaultPermission(String roleCode, String menuCode) {
        return switch (roleCode) {
            case "SYSTEM_ADMIN" -> FULL;
            case "HR_ADMIN" -> switch (menuCode) {
                case "dashboard", "company", "auditLog" -> READ_ONLY;
                case "site", "orgUnit", "jobPosition", "shift", "masterPolicy", "userInvitations" -> CRUD;
                case "employee", "onboarding", "career", "mutation", "disciplinary", "exitClearance", "attendance", "leave" -> FULL;
                default -> NONE;
            };
            case "PAYROLL_OFFICER" -> switch (menuCode) {
                case "dashboard", "company", "site", "orgUnit", "jobPosition", "employee", "shift", "attendance", "masterPolicy", "auditLog" -> READ_ONLY;
                case "compensation", "payroll" -> FULL;
                case "leave" -> READ_ONLY;
                default -> NONE;
            };
            case "AUDITOR" -> "roleAccess".equals(menuCode) ? NONE : READ_ONLY;
            case "MANAGER" -> switch (menuCode) {
                case "dashboard", "career", "mutation" -> READ_ONLY;
                case "onboarding", "exitClearance", "attendance", "leave" -> new MenuPermissionFlags(true, true, true, false, true);
                default -> NONE;
            };
            case "UNIT_PIC" -> switch (menuCode) {
                case "dashboard" -> READ_ONLY;
                case "onboarding", "exitClearance" -> new MenuPermissionFlags(true, false, true, false, false);
                case "attendance", "leave" -> new MenuPermissionFlags(true, true, false, false, false);
                default -> NONE;
            };
            case "CLIENT_SUPERVISOR" -> switch (menuCode) {
                case "dashboard", "employee", "shift" -> READ_ONLY;
                case "exitClearance" -> new MenuPermissionFlags(true, false, true, false, false);
                case "attendance", "leave" -> new MenuPermissionFlags(true, true, false, false, true);
                default -> NONE;
            };
            case "EMPLOYEE" -> switch (menuCode) {
                case "dashboard", "shift" -> READ_ONLY;
                case "attendance", "leave" -> new MenuPermissionFlags(true, true, false, false, false);
                default -> NONE;
            };
            default -> NONE;
        };
    }

    private static void requireSystemAdmin(HrisSessionPrincipal actor) {
        if (actor == null || !actor.roles().contains("SYSTEM_ADMIN")) {
            throw new AccessDeniedException("Hanya SYSTEM_ADMIN yang dapat mengelola hak akses menu.");
        }
    }

    private static String correlationId() {
        String id = MDC.get(CorrelationIdFilter.MDC_KEY);
        return id != null ? id : UUID.randomUUID().toString();
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("Gagal serialisasi JSON.", ex);
        }
    }

    private <T> T fromJson(String json, Class<T> clazz) {
        try {
            return objectMapper.readValue(json, clazz);
        } catch (Exception ex) {
            throw new IllegalStateException("Gagal deserialisasi JSON.", ex);
        }
    }
}
