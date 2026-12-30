package hris.ess.tenancy;

import java.util.Objects;

/**
 * Penyimpan konteks tenant aktif per request/eksekusi untuk isolasi multi-tenant dan RLS PostgreSQL pada ESS.
 */
public final class TenantContext {

    private static final ThreadLocal<Long> CURRENT_TENANT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void setTenantId(Long tenantId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        CURRENT_TENANT.set(tenantId);
    }

    public static Long getTenantId() {
        return CURRENT_TENANT.get();
    }

    public static Long requireTenantId() {
        Long tenantId = CURRENT_TENANT.get();
        if (tenantId == null) {
            throw new IllegalStateException("Tenant context is not set for the current execution");
        }
        return tenantId;
    }

    public static void clear() {
        CURRENT_TENANT.remove();
    }
}
