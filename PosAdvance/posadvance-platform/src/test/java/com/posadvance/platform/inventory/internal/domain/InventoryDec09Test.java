package com.posadvance.platform.inventory.internal.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Test DEC-09/BUG-008 viết nguồn, NOT_RUN theo chỉ đạo Master V4. */
class InventoryDec09Test {

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private static List<InventoryValuation.CostLayer> layers() {
        return List.of(
                new InventoryValuation.CostLayer("LOT-A", bd("10"), bd("100"), Instant.parse("2026-01-01T00:00:00Z")),
                new InventoryValuation.CostLayer("LOT-B", bd("10"), bd("200"), Instant.parse("2026-02-01T00:00:00Z")));
    }

    @Test
    void availableIsSellableMinusActiveReservedWithoutClamp() {
        assertEquals(bd("7"), InventoryAvailability.available(bd("10"), bd("3")));
        assertThrows(IllegalStateException.class,
                () -> InventoryAvailability.available(bd("2"), bd("3")));
        assertThrows(IllegalArgumentException.class,
                () -> InventoryAvailability.available(bd("-1"), bd("0")));
    }

    @Test
    void draftCartCannotReserveAndPaymentTtlDefaultsThirtyMinutes() {
        assertThrows(IllegalArgumentException.class,
                () -> InventoryAvailability.requireReservableReference("CART"));
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        assertTrue(InventoryAvailability.isActive(created, created.plus(Duration.ofMinutes(29)), null));
        assertFalse(InventoryAvailability.isActive(created, created.plus(Duration.ofMinutes(30)), null));
    }

    @Test
    void fourValuationMethodsAreDistinctFromPhysicalPicking() {
        assertEquals(bd("2000.0000"), InventoryValuation.issue(
                InventoryValuation.Method.SPECIFIC_IDENTIFICATION, layers(), bd("10"), "LOT-B").lineCogs());
        assertEquals(bd("2000.0000"), InventoryValuation.issue(
                InventoryValuation.Method.FIFO, layers(), bd("15"), null).lineCogs());
        assertEquals(bd("1500.0000"), InventoryValuation.issue(
                InventoryValuation.Method.MOVING_WEIGHTED_AVERAGE, layers(), bd("10"), null).lineCogs());
        var periodic = InventoryValuation.issue(
                InventoryValuation.Method.PERIODIC_WEIGHTED_AVERAGE, layers(), bd("10"), null);
        assertTrue(periodic.provisional());
        assertThrows(IllegalArgumentException.class, () -> InventoryValuation.issue(
                InventoryValuation.Method.FIFO, layers(), bd("21"), null));
    }

    @Test
    void concurrentPartialCommitReleaseNeverExceedsHeld() throws Exception {
        AtomicReference<InventoryAvailability.PartialTransition> ledger = new AtomicReference<>(
                new InventoryAvailability.PartialTransition(bd("10"), bd("0"), bd("0")));
        AtomicInteger successes = new AtomicInteger();
        int threads = 20;
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                int index = i;
                executor.submit(() -> {
                    start.await();
                    synchronized (ledger) {
                        try {
                            ledger.set(index % 2 == 0
                                    ? ledger.get().commit(bd("1"))
                                    : ledger.get().release(bd("1")));
                            successes.incrementAndGet();
                        } catch (IllegalArgumentException expected) {
                            // Phần vượt held bị từ chối exactly-once.
                        }
                    }
                    return null;
                });
            }
            start.countDown();
        }
        assertEquals(10, successes.get());
        assertTrue(ledger.get().terminal());
        assertEquals(bd("0"), ledger.get().remaining());
    }
}
