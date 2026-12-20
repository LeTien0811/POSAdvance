package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class StockReceiptPlanner6A6aTest {

    private static final LocalDateTime RECEIVED = LocalDateTime.of(2026, 12, 20, 9, 0);

    @Test
    void thungReceiptConvertsToBaseQuantityAndBaseUnitCost() {
        var plan = StockReceiptPlanner.plan(InventoryTrackingMode.LOT_TRACKED,
                new BigDecimal("2"), new BigDecimal("240000"), new BigDecimal("24"),
                "LOT-01", RECEIVED.minusDays(10), RECEIVED.plusMonths(6), RECEIVED);
        assertTrue(plan.lotTracked());
        assertEquals(0, new BigDecimal("48").compareTo(plan.baseQuantity()));
        assertEquals(0, new BigDecimal("10000").compareTo(plan.baseUnitCost()));
    }

    @Test
    void trackedReceiptWithoutLotKeepsBaseUnit() {
        var plan = StockReceiptPlanner.plan(InventoryTrackingMode.TRACKED,
                new BigDecimal("10.5"), new BigDecimal("5000"), BigDecimal.ONE,
                null, null, null, RECEIVED);
        assertFalse(plan.lotTracked());
        assertEquals(0, new BigDecimal("10.5").compareTo(plan.baseQuantity()));
        assertEquals(0, new BigDecimal("5000").compareTo(plan.baseUnitCost()));
    }

    @Test
    void lotTrackedWithoutLotCodeBlocked() {
        var ex = assertThrows(RuntimeException.class, () -> StockReceiptPlanner.plan(
                InventoryTrackingMode.BATCH, new BigDecimal("1"), new BigDecimal("100"),
                BigDecimal.ONE, " ", null, null, RECEIVED));
        assertTrue(ex.getMessage().contains("RECEIPT_LOT_CODE_REQUIRED"));
    }

    @Test
    void trackedWithLotCodeBlocked() {
        var ex = assertThrows(RuntimeException.class, () -> StockReceiptPlanner.plan(
                InventoryTrackingMode.TRACKED, new BigDecimal("1"), new BigDecimal("100"),
                BigDecimal.ONE, "LOT-01", null, null, RECEIVED));
        assertTrue(ex.getMessage().contains("RECEIPT_LOT_NOT_APPLICABLE"));
    }

    @Test
    void untrackedReceiptBlocked() {
        var ex = assertThrows(RuntimeException.class, () -> StockReceiptPlanner.plan(
                InventoryTrackingMode.UNTRACKED, new BigDecimal("1"), new BigDecimal("100"),
                BigDecimal.ONE, null, null, null, RECEIVED));
        assertTrue(ex.getMessage().contains("RECEIPT_UNTRACKED_PRODUCT"));
    }

    @Test
    void expiredLotReceiptBlocked() {
        var ex = assertThrows(RuntimeException.class, () -> StockReceiptPlanner.plan(
                InventoryTrackingMode.LOT_TRACKED, new BigDecimal("1"), new BigDecimal("100"),
                BigDecimal.ONE, "LOT-OLD", RECEIVED.minusYears(1), RECEIVED.minusDays(1), RECEIVED));
        assertTrue(ex.getMessage().contains("RECEIPT_LOT_EXPIRED"));
    }

    @Test
    void expiryBeforeManufacturedBlocked() {
        var ex = assertThrows(RuntimeException.class, () -> StockReceiptPlanner.plan(
                InventoryTrackingMode.LOT_TRACKED, new BigDecimal("1"), new BigDecimal("100"),
                BigDecimal.ONE, "LOT-01", RECEIVED, RECEIVED.minusDays(1), RECEIVED));
        assertTrue(ex.getMessage().contains("RECEIPT_LOT_EXPIRY_INVALID"));
    }
}
