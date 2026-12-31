package hris.hrms.rbac.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.rbac.dto.RbacDtos.RolePermissionMatrixResponse;
import hris.hrms.rbac.dto.RbacDtos.UpdateRolePermissionsRequest;
import hris.hrms.rbac.service.MenuPermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

/**
 * Endpoint administrasi Dynamic Menu RBAC khusus {@code SYSTEM_ADMIN}.
 */
@RestController
@RequestMapping("/api/v1/admin/role-permissions")
public class RolePermissionController {

    private final MenuPermissionService permissionService;

    public RolePermissionController(MenuPermissionService permissionService) {
        this.permissionService = Objects.requireNonNull(permissionService);
    }

    @GetMapping
    public RolePermissionMatrixResponse getMatrix(@AuthenticationPrincipal HrisSessionPrincipal actor) {
        return permissionService.getAdminMatrix(actor);
    }

    @PutMapping
    public RolePermissionMatrixResponse updateMatrix(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpdateRolePermissionsRequest request,
            HttpServletRequest http
    ) {
        return permissionService.updateAdminMatrix(
                actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }
}
