package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StockDailyClosePlanner6A7Test {

    private StockDailyClosePlanner.TypeRow row(String product, MovementType type,
                                               String net, String in, String out, long count) {
        return new StockDailyClosePlanner.TypeRow(product, type,
                new BigDecimal(net), new BigDecimal(in), new BigDecimal(out), count);
    }

    @Test
    void aggregatesAllMovementTypesNotOnlySale() {
        // Ban 48 Lon + tra 24 + nhap 96 + dieu chuyen ra 12 trong ngay:
        // ban chot cu chi gom SALE, 6A-7 gom moi loai movement.
        var plan = StockDailyClosePlanner.plan(List.of(
                row("p1", MovementType.SALE, "-48", "0", "48", 2),
                row("p1", MovementType.SALE_RETURN, "24", "24", "0", 1),
                row("p1", MovementType.RECEIPT, "96", "96", "0", 1),
                row("p1", MovementType.TRANSFER_OUT, "-12", "0", "12", 1)),
                Map.of("p1", new BigDecimal("60")),
                Map.of("p1", new BigDecimal("60")),
                Map.of("p1", new BigDecimal("60")));
        assertEquals(1, plan.items().size());
        var item = plan.items().get(0);
        assertEquals(0, new BigDecimal("48").compareTo(item.soldQty()));
        assertEquals(0, new BigDecimal("24").compareTo(item.returnedQty()));
        assertEquals(0, new BigDecimal("120").compareTo(item.inQty()));
        assertEquals(0, new BigDecimal("60").compareTo(item.outQty()));
        assertEquals(0, new BigDecimal("60").compareTo(item.netDelta()));
        assertEquals(5, item.movementCount());
        assertEquals(0, new BigDecimal("48").compareTo(plan.totalSaleQuantity()));
        assertEquals(5, plan.totalMovementCount());
        assertFalse(item.hasDiscrepancy());
        assertEquals(0, plan.discrepancyProductCount());
    }

    @Test
    void postDraftSaleIsIncludedWhenReplannedAtPost() {
        // Nhap tao luc sang chi co 1 movement ban; ban them sau nhap roi
        // POST tinh lai: plan tai POST phai gom ca movement phat sinh.
        var draft = StockDailyClosePlanner.plan(List.of(
                row("p1", MovementType.SALE, "-10", "0", "10", 1)),
                Map.of(), Map.of(), Map.of());
        var posted = StockDailyClosePlanner.plan(List.of(
                row("p1", MovementType.SALE, "-34", "0", "34", 3)),
                Map.of(), Map.of(), Map.of());
        assertEquals(1, draft.totalMovementCount());
        assertEquals(3, posted.totalMovementCount());
        assertEquals(0, new BigDecimal("34").compareTo(posted.totalSaleQuantity()));
    }

    @Test
    void balanceAndLotDiscrepancyReportedNotHidden() {
        // Ton tong 55 nhung movement toan thoi gian chi 60 (lech -5),
        // tong ton lo 50 lech ton tong -5: bao cao ca hai, khong tu sua.
        var plan = StockDailyClosePlanner.plan(List.of(
                row("p1", MovementType.SALE, "-5", "0", "5", 1)),
                Map.of("p1", new BigDecimal("55")),
                Map.of("p1", new BigDecimal("50")),
                Map.of("p1", new BigDecimal("60")));
        var item = plan.items().get(0);
        assertEquals(0, new BigDecimal("-5").compareTo(item.balanceDiscrepancyQty()));
        assertEquals(0, new BigDecimal("-5").compareTo(item.lotDiscrepancyQty()));
        assertTrue(item.hasDiscrepancy());
        assertEquals(1, plan.discrepancyProductCount());
    }

    @Test
    void trackedProductWithoutLotsHasNullLotReconciliation() {
        var plan = StockDailyClosePlanner.plan(List.of(
                row("p1", MovementType.SALE, "-5", "0", "5", 1)),
                Map.of("p1", new BigDecimal("95")),
                Map.of(),
                Map.of("p1", new BigDecimal("95")));
        var item = plan.items().get(0);
        assertNull(item.lotOnHandQty());
        assertNull(item.lotDiscrepancyQty());
        assertFalse(item.hasDiscrepancy());
    }

    @Test
    void emptyWindowPlansZero() {
        var plan = StockDailyClosePlanner.plan(List.of(), Map.of(), Map.of(), Map.of());
        assertTrue(plan.items().isEmpty());
        assertEquals(0, plan.totalMovementCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(plan.netQuantityDelta()));
    }
}
