package hris.hrms.notification;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NotificationOutboxWorkerTest {

    @Test
    void shouldComputeExponentialBackoffCappedAtOneHour() {
        assertEquals(60L, NotificationOutboxWorker.computeBackoffSeconds(1));
        assertEquals(120L, NotificationOutboxWorker.computeBackoffSeconds(2));
        assertEquals(240L, NotificationOutboxWorker.computeBackoffSeconds(3));
        assertEquals(480L, NotificationOutboxWorker.computeBackoffSeconds(4));
        assertEquals(3600L, NotificationOutboxWorker.computeBackoffSeconds(10));
    }
}
