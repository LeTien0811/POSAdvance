package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StockIssueTakePlanner6A6cTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 12, 0);

    private StockIssueTakePlanner.LotCandidate lot(String id, String code, String status,
                                                   String available, LocalDateTime expiry,
                                                   LocalDateTime received) {
        return new StockIssueTakePlanner.LotCandidate(id, code, status,
                new BigDecimal(available), new BigDecimal("10000"), expiry, received);
    }

    @Test
    void thungIssueAndTakeConvertToBaseQuantity() {
        var issue = StockIssueTakePlanner.planIssue(InventoryTrackingMode.LOT_TRACKED,
                new BigDecimal("2"), new BigDecimal("24"), null);
        assertTrue(issue.lotTracked());
        assertEquals(0, new BigDecimal("48").compareTo(issue.baseQuantity()));
        var take = StockIssueTakePlanner.planTake(InventoryTrackingMode.TRACKED,
                BigDecimal.ZERO, new BigDecimal("24"), null);
        assertFalse(take.lotTracked());
        assertEquals(0, BigDecimal.ZERO.compareTo(take.baseQuantity()));
    }

    @Test
    void trackedWithLotAndUntrackedBlocked() {
        var tracked = assertThrows(RuntimeException.class, () -> StockIssueTakePlanner.planIssue(
                InventoryTrackingMode.TRACKED, BigDecimal.ONE, BigDecimal.ONE, "LOT-01"));
        assertTrue(tracked.getMessage().contains("ISSUE_LOT_NOT_APPLICABLE"));
        var untracked = assertThrows(RuntimeException.class, () -> StockIssueTakePlanner.planTake(
                InventoryTrackingMode.UNTRACKED, BigDecimal.ONE, BigDecimal.ONE, null));
        assertTrue(untracked.getMessage().contains("STOCK_TAKE_UNTRACKED_PRODUCT"));
        var zeroIssue = assertThrows(RuntimeException.class, () -> StockIssueTakePlanner.planIssue(
                InventoryTrackingMode.TRACKED, BigDecimal.ZERO, BigDecimal.ONE, null));
        assertTrue(zeroIssue.getMessage().contains("ISSUE_LINE_INVALID"));
    }

    @Test
    void fefoDecreaseTakesExpiredLotFirstForPhysicalIssue() {
        var allocations = StockIssueTakePlanner.allocateDecrease("ISSUE", List.of(
                lot("lot-fresh", "FRESH", "ACTIVE", "100", NOW.plusMonths(6), NOW.minusDays(5)),
                lot("lot-expired", "OLD", "EXPIRED", "30", NOW.minusDays(1), NOW.minusDays(90))),
                "FEFO", new BigDecimal("48"), null);
        assertEquals(2, allocations.size());
        assertEquals("OLD", allocations.get(0).lot().lotCode());
        assertEquals(0, new BigDecimal("30").compareTo(allocations.get(0).baseQuantity()));
        assertEquals("FRESH", allocations.get(1).lot().lotCode());
        assertEquals(0, new BigDecimal("18").compareTo(allocations.get(1).baseQuantity()));
    }

    @Test
    void explicitLotRestrictsAndInsufficientBlocked() {
        var candidates = List.of(
                lot("lot-a", "A", "ACTIVE", "10", NOW.plusMonths(1), NOW.minusDays(10)),
                lot("lot-b", "B", "ACTIVE", "100", NOW.plusMonths(2), NOW.minusDays(5)));
        var explicit = StockIssueTakePlanner.allocateDecrease("STOCK_TAKE", candidates,
                "FIFO", new BigDecimal("10"), "A");
        assertEquals(1, explicit.size());
        assertEquals("A", explicit.get(0).lot().lotCode());
        var insufficient = assertThrows(RuntimeException.class, () ->
                StockIssueTakePlanner.allocateDecrease("STOCK_TAKE", candidates,
                        "FIFO", new BigDecimal("11"), "A"));
        assertTrue(insufficient.getMessage().contains("STOCK_TAKE_INSUFFICIENT_LOTS"));
    }
}
