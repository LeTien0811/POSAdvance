package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StockTransferPlanner6A6bTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 12, 0);

    private StockTransferPlanner.LotCandidate lot(String id, String code, String available,
                                                  LocalDateTime expiry, LocalDateTime received) {
        return new StockTransferPlanner.LotCandidate(id, code, "ACTIVE",
                new BigDecimal(available), new BigDecimal("10000"),
                received.minusDays(30), expiry, received);
    }

    @Test
    void thungTransferConvertsToBaseQuantity() {
        var plan = StockTransferPlanner.plan(InventoryTrackingMode.LOT_TRACKED,
                new BigDecimal("2"), new BigDecimal("24"), null);
        assertTrue(plan.lotTracked());
        assertEquals(0, new BigDecimal("48").compareTo(plan.baseQuantity()));
    }

    @Test
    void trackedWithExplicitLotBlockedAndUntrackedBlocked() {
        var tracked = assertThrows(RuntimeException.class, () -> StockTransferPlanner.plan(
                InventoryTrackingMode.TRACKED, BigDecimal.ONE, BigDecimal.ONE, "LOT-01"));
        assertTrue(tracked.getMessage().contains("TRANSFER_LOT_NOT_APPLICABLE"));
        var untracked = assertThrows(RuntimeException.class, () -> StockTransferPlanner.plan(
                InventoryTrackingMode.UNTRACKED, BigDecimal.ONE, BigDecimal.ONE, null));
        assertTrue(untracked.getMessage().contains("TRANSFER_UNTRACKED_PRODUCT"));
    }

    @Test
    void fefoAllocatesAcrossLotsAndSkipsExpired() {
        var allocations = StockTransferPlanner.allocateLots(List.of(
                lot("lot-late", "LATE", "100", NOW.plusMonths(6), NOW.minusDays(20)),
                lot("lot-expired", "OLD", "100", NOW.minusDays(1), NOW.minusDays(90)),
                lot("lot-early", "EARLY", "30", NOW.plusMonths(1), NOW.minusDays(10))),
                "FEFO", new BigDecimal("48"), null, NOW);
        assertEquals(2, allocations.size());
        assertEquals("EARLY", allocations.get(0).lot().lotCode());
        assertEquals(0, new BigDecimal("30").compareTo(allocations.get(0).baseQuantity()));
        assertEquals("LATE", allocations.get(1).lot().lotCode());
        assertEquals(0, new BigDecimal("18").compareTo(allocations.get(1).baseQuantity()));
    }

    @Test
    void fifoUsesReceivedOrderAndExplicitLotRestrictsPool() {
        var candidates = List.of(
                lot("lot-new", "NEW", "100", NOW.plusMonths(1), NOW.minusDays(1)),
                lot("lot-old", "OLD", "100", NOW.plusMonths(9), NOW.minusDays(30)));
        var fifo = StockTransferPlanner.allocateLots(candidates, "FIFO",
                new BigDecimal("10"), null, NOW);
        assertEquals("OLD", fifo.get(0).lot().lotCode());
        var explicit = StockTransferPlanner.allocateLots(candidates, "FIFO",
                new BigDecimal("10"), "NEW", NOW);
        assertEquals("NEW", explicit.get(0).lot().lotCode());
    }

    @Test
    void insufficientAvailableLotsBlocked() {
        var ex = assertThrows(RuntimeException.class, () -> StockTransferPlanner.allocateLots(
                List.of(lot("lot-1", "LOT-01", "20", NOW.plusMonths(1), NOW.minusDays(1))),
                "FEFO", new BigDecimal("48"), null, NOW));
        assertTrue(ex.getMessage().contains("TRANSFER_INSUFFICIENT_LOTS"));
    }

    @Test
    void explicitExpiredLotBlocked() {
        var ex = assertThrows(RuntimeException.class, () -> StockTransferPlanner.allocateLots(
                List.of(lot("lot-1", "OLD", "100", NOW.minusDays(1), NOW.minusDays(90))),
                "FEFO", BigDecimal.ONE, "OLD", NOW));
        assertTrue(ex.getMessage().contains("TRANSFER_LOT_EXPIRED"));
    }

    @Test
    void partialReceiveChunksInAllocationOrderAndExcessBlocked() {
        var remaining = List.of(
                new StockTransferPlanner.RemainingAllocation("a1", new BigDecimal("30")),
                new StockTransferPlanner.RemainingAllocation("a2", new BigDecimal("18")));
        var chunks = StockTransferPlanner.receiveChunks(remaining, new BigDecimal("40"));
        assertEquals(2, chunks.size());
        assertEquals(0, new BigDecimal("30").compareTo(chunks.get(0).baseQuantity()));
        assertEquals(0, new BigDecimal("10").compareTo(chunks.get(1).baseQuantity()));
        var ex = assertThrows(RuntimeException.class, () ->
                StockTransferPlanner.receiveChunks(remaining, new BigDecimal("49")));
        assertTrue(ex.getMessage().contains("TRANSFER_RECEIVE_EXCESS"));
    }
}
