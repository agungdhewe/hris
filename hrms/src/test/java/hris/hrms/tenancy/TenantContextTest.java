package hris.hrms.tenancy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TenantContextTest {

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    void shouldStoreAndClearTenantId() {
        assertNull(TenantContext.getTenantId());
        assertThrows(IllegalStateException.class, TenantContext::requireTenantId);

        TenantContext.setTenantId(42L);
        assertEquals(42L, TenantContext.requireTenantId());

        TenantContext.clear();
        assertNull(TenantContext.getTenantId());
    }
}
