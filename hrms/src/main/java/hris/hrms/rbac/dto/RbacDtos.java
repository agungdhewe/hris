package hris.hrms.rbac.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public final class RbacDtos {

    private RbacDtos() {
    }

    public enum MenuAction {
        READ,
        CREATE,
        UPDATE,
        DELETE,
        APPROVE
    }

    public record AppMenuRow(
            int id,
            String menuCode,
            String menuGroup,
            String label,
            String moduleCode,
            int sortOrder,
            boolean isSystemOnly,
            boolean isActive
    ) {
    }

    public record MenuPermissionFlags(
            boolean canRead,
            boolean canCreate,
            boolean canUpdate,
            boolean canDelete,
            boolean canApprove
    ) {
        public boolean allows(MenuAction action) {
            return switch (action) {
                case READ -> canRead;
                case CREATE -> canCreate;
                case UPDATE -> canUpdate;
                case DELETE -> canDelete;
                case APPROVE -> canApprove;
            };
        }
    }

    public record RoleMenuPermissionRow(
            String roleCode,
            String menuCode,
            boolean canRead,
            boolean canCreate,
            boolean canUpdate,
            boolean canDelete,
            boolean canApprove
    ) {
    }

    public record RolePermissionMatrixResponse(
            List<AppMenuRow> menus,
            List<String> roles,
            List<RoleMenuPermissionRow> permissions
    ) {
    }

    public record RoleMenuPermissionInput(
            @NotBlank String roleCode,
            @NotBlank String menuCode,
            boolean canRead,
            boolean canCreate,
            boolean canUpdate,
            boolean canDelete,
            boolean canApprove
    ) {
    }

    public record UpdateRolePermissionsRequest(
            @NotEmpty @Valid List<RoleMenuPermissionInput> permissions
    ) {
    }
}
