package hris.hrms.common.idempotency;

import java.time.Duration;

/**
 * Kebijakan TTL Idempotency-Key per kategori operasi (docs/implementation-todo.md 0.7).
 */
public enum IdempotencyScope {
    ATTENDANCE_WORKFLOW(Duration.ofHours(24)),
    MASTER_MUTATION(Duration.ofDays(7)),
    PAYROLL_WEBHOOK(Duration.ofDays(90));

    private final Duration ttl;

    IdempotencyScope(Duration ttl) {
        this.ttl = ttl;
    }

    public Duration ttl() {
        return ttl;
    }
}
