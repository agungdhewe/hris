package hris.hrms.tenancy;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Layanan untuk menerapkan variabel sesi transaksi PostgreSQL Row-Level Security (RLS)
 * {@code app.tenant_id} secara aman (parameterized {@code set_config(..., true)}).
 */
@Service
public class TenantRlsService {

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    public TenantRlsService(JdbcTemplate jdbcTemplate, TransactionTemplate transactionTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.transactionTemplate = Objects.requireNonNull(transactionTemplate);
    }

    /**
     * Menerapkan {@code TenantContext.requireTenantId()} ke transaksi PostgreSQL yang sedang aktif.
     */
    public void applyCurrentTenantToTransaction() {
        Long tenantId = TenantContext.requireTenantId();
        setLocalTenantId(tenantId);
    }

    /**
     * Menjalankan aksi di dalam transaksi baru dengan konteks tenant dan RLS aktif,
     * lalu memulihkan konteks tenant sebelumnya setelah selesai.
     */
    public <T> T executeInTenantTransaction(Long tenantId, Supplier<T> action) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(action, "action must not be null");

        Long previous = TenantContext.getTenantId();
        try {
            TenantContext.setTenantId(tenantId);
            return transactionTemplate.execute(status -> {
                setLocalTenantId(tenantId);
                return action.get();
            });
        } finally {
            if (previous != null) {
                TenantContext.setTenantId(previous);
            } else {
                TenantContext.clear();
            }
        }
    }

    public void executeInTenantTransaction(Long tenantId, Runnable action) {
        executeInTenantTransaction(tenantId, () -> {
            action.run();
            return null;
        });
    }

    /**
     * Menyetel {@code app.tenant_id} secara transaction-local ({@code is_local = true}) agar
     * PostgreSQL Row-Level Security (RLS) otomatis mereset saat transaksi selesai dan aman untuk connection pool.
     */
    private void setLocalTenantId(Long tenantId) {
        jdbcTemplate.queryForObject(
                "SELECT set_config('app.tenant_id', ?, true)",
                String.class,
                String.valueOf(tenantId)
        );
    }
}
