package com.posadvance.platform.inventory.internal.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Quy tắc availability 6A-2: hạn tường minh và số bán được theo đơn vị. */
class InventoryAvailability6A2Test {

    @Test
    void expiredAtBoundaryIsHalfOpen() {
        var expiresAt = Instant.parse("2026-12-20T00:15:00Z");
        assertFalse(InventoryAvailability.isExpired(expiresAt, expiresAt.minusSeconds(1)));
        assertTrue(InventoryAvailability.isExpired(expiresAt, expiresAt));
        assertTrue(InventoryAvailability.isExpired(expiresAt, expiresAt.plusSeconds(1)));
    }

    @Test
    void sellableQuantityConvertsBaseToSellingUnit() {
        // 25 Lon khả dụng, Thùng = 24 Lon -> bán được 1.0416 Thùng (làm tròn xuống).
        assertEquals(new BigDecimal("1.0416"),
                InventoryAvailability.sellableQuantity(new BigDecimal("25"), new BigDecimal("24")));
        assertEquals(new BigDecimal("25.0000"),
                InventoryAvailability.sellableQuantity(new BigDecimal("25"), BigDecimal.ONE));
        assertEquals(new BigDecimal("0.0000"),
                InventoryAvailability.sellableQuantity(BigDecimal.ZERO, new BigDecimal("24")));
    }

    @Test
    void sellableQuantityRejectsInvalidInputs() {
        assertThrows(IllegalArgumentException.class,
                () -> InventoryAvailability.sellableQuantity(new BigDecimal("-1"), BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class,
                () -> InventoryAvailability.sellableQuantity(BigDecimal.ONE, new BigDecimal("0.5")));
        assertThrows(IllegalArgumentException.class,
                () -> InventoryAvailability.sellableQuantity(BigDecimal.ONE, null));
    }
}
