package com.posadvance.platform.product.api;

import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import com.posadvance.platform.product.api.enums.PriceSource;
import com.posadvance.platform.product.api.spi.CategoryLookupSpi;
import com.posadvance.platform.product.api.spi.ProductInventoryLookupSpi;
import com.posadvance.platform.product.api.spi.ProductPricingLookupSpi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Kiểm tra invariant của contract Product dùng chung giữa Price, Inventory
 * và Order. Chỉ là test source, chưa chạy (NOT_RUN) theo quy định thực thi.
 */
class ProductContractTest {

    @Test
    void lotTrackedSnapshotRequiresExplicitPickingPolicy() {
        UUID id = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () ->
                new ProductConfigurationApi.Snapshot(id, InventoryTrackingMode.LOT_TRACKED, "CAI", null));
        assertThrows(IllegalArgumentException.class, () ->
                new ProductConfigurationApi.Snapshot(id, InventoryTrackingMode.BATCH, "CAI", "LIFO"));

        var snapshot = new ProductConfigurationApi.Snapshot(
                id, InventoryTrackingMode.LOT_TRACKED, "CAI", "FEFO");
        assertEquals("FEFO", snapshot.pickingPolicy());
    }

    @Test
    void trackedSnapshotDoesNotRequirePickingPolicy() {
        var snapshot = new ProductConfigurationApi.Snapshot(
                UUID.randomUUID(), InventoryTrackingMode.TRACKED, "CAI", null);
        assertNull(snapshot.pickingPolicy());
        assertThrows(IllegalArgumentException.class, () ->
                new ProductConfigurationApi.Snapshot(
                        UUID.randomUUID(), InventoryTrackingMode.TRACKED, " ", null));
    }

    @Test
    void restockDecisionRequiresTenantScopeAndPolicyVersion() {
        assertThrows(IllegalArgumentException.class, () ->
                new ProductRestockPolicyApi.Decision(true, "M1", "S1", "P1", " "));
        var decision = new ProductRestockPolicyApi.Decision(true, "M1", "S1", "P1", "v3");
        assertEquals("v3", decision.policyVersion());
    }

    @Test
    void stockSummaryKeepsUnknownReservedDistinctFromZero() {
        var summary = new ProductInventoryLookupSpi.StockSummary(
                "P1", "S1", new BigDecimal("-2"), new BigDecimal("-2"), null);
        assertNull(summary.reservedQuantity());
        assertThrows(IllegalArgumentException.class, () ->
                new ProductInventoryLookupSpi.StockSummary("P1", "S1", null, BigDecimal.ZERO, null));
    }

    @Test
    void effectivePriceSummaryRejectsNegativeAndIncompletePromotionEvidence() {
        assertThrows(IllegalArgumentException.class, () ->
                new ProductPricingLookupSpi.EffectivePriceSummary(
                        "P1", new BigDecimal("-1"), "VND", PriceSource.MERCHANT_BASE, false, null));
        assertThrows(IllegalArgumentException.class, () ->
                new ProductPricingLookupSpi.EffectivePriceSummary(
                        "P1", null, "VND", null, true, "KM"));
        var unconfigured = new ProductPricingLookupSpi.EffectivePriceSummary(
                "P1", null, "VND", null, false, null);
        assertNull(unconfigured.effectivePrice());
    }

    @Test
    void categorySummaryRequiresIdentityAndName() {
        assertThrows(IllegalArgumentException.class, () ->
                new CategoryLookupSpi.CategorySummary("C1", " "));
        assertEquals("Đồ uống", new CategoryLookupSpi.CategorySummary("C1", "Đồ uống").name());
    }
}
