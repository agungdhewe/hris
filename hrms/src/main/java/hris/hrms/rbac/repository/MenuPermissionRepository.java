package hris.hrms.rbac.repository;

import hris.hrms.rbac.dto.RbacDtos.AppMenuRow;
import hris.hrms.rbac.dto.RbacDtos.RoleMenuPermissionRow;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Objects;

@Repository
public class MenuPermissionRepository {

    private final JdbcTemplate jdbcTemplate;

    public MenuPermissionRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public List<AppMenuRow> listActiveMenus() {
        return jdbcTemplate.query("""
                SELECT id, menu_code, menu_group, label, module_code, sort_order, is_system_only, is_active
                FROM hrms.app_menu
                WHERE is_active = true
                ORDER BY sort_order ASC, id ASC
                """, (rs, i) -> new AppMenuRow(
                rs.getInt("id"),
                rs.getString("menu_code"),
                rs.getString("menu_group"),
                rs.getString("label"),
                rs.getString("module_code"),
                rs.getInt("sort_order"),
                rs.getBoolean("is_system_only"),
                rs.getBoolean("is_active")
        ));
    }

    public List<RoleMenuPermissionRow> listPermissionsForTenant(long tenantId) {
        return jdbcTemplate.query("""
                SELECT role_code, menu_code, can_read, can_create, can_update, can_delete, can_approve
                FROM hrms.role_menu_permission
                WHERE tenant_id = ?
                ORDER BY role_code ASC, menu_code ASC
                """, (rs, i) -> new RoleMenuPermissionRow(
                rs.getString("role_code"),
                rs.getString("menu_code"),
                rs.getBoolean("can_read"),
                rs.getBoolean("can_create"),
                rs.getBoolean("can_update"),
                rs.getBoolean("can_delete"),
                rs.getBoolean("can_approve")
        ), tenantId);
    }

    public void upsertPermission(
            long tenantId, String roleCode, String menuCode,
            boolean canRead, boolean canCreate, boolean canUpdate, boolean canDelete, boolean canApprove,
            long actorId
    ) {
        jdbcTemplate.update("""
                INSERT INTO hrms.role_menu_permission
                (tenant_id, role_code, menu_code, can_read, can_create, can_update, can_delete, can_approve, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), ?)
                ON CONFLICT (tenant_id, role_code, menu_code)
                DO UPDATE SET can_read = EXCLUDED.can_read,
                              can_create = EXCLUDED.can_create,
                              can_update = EXCLUDED.can_update,
                              can_delete = EXCLUDED.can_delete,
                              can_approve = EXCLUDED.can_approve,
                              updated_at = NOW(),
                              updated_by = EXCLUDED.updated_by
                """, tenantId, roleCode, menuCode, canRead, canCreate, canUpdate, canDelete, canApprove, actorId);
    }
}
