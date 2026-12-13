package com.posadvance.platform.inventory.internal.inventory.service;

import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.reservation.ReservedQuantityQuery;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** BUG-008: batch reserved có scope, available không clamp. NOT_RUN. */
class ProductInventoryLookupSpiImplTest {

    @Test
    @SuppressWarnings("unchecked")
    void storeSummarySubtractsMatchingActiveReservedWithinMerchantScope() {
        InventoryBalanceRepository balances = mock(InventoryBalanceRepository.class);
        ReservedQuantityQuery reserved = mock(ReservedQuantityQuery.class);
        EntityManager entityManager = mock(EntityManager.class);
        TypedQuery<Object[]> query = mock(TypedQuery.class);
        InventoryBalance balance = InventoryBalance.builder()
                .merchantId("MERCHANT-A").storeId("STORE-A").merchantProductId("PRODUCT-A")
                .onHandQty(new BigDecimal("10")).averageUnitCost(new BigDecimal("100")).build();
        when(balances.findByMerchantIdAndStoreIdAndMerchantProductIdIn(
                eq("MERCHANT-A"), eq("STORE-A"), any())).thenReturn(List.of(balance));
        when(reserved.activeReserved(eq("MERCHANT-A"), anyCollection(), anyCollection()))
                .thenReturn(Map.of("STORE-A", Map.of("PRODUCT-A", new BigDecimal("3"))));
        when(entityManager.createQuery(any(String.class), eq(Object[].class))).thenReturn(query);
        when(query.setParameter(any(String.class), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());
        var spi = new ProductInventoryLookupSpiImpl(balances, reserved, entityManager);

        var result = spi.getStoreStockSummaries("MERCHANT-A", "STORE-A", List.of("PRODUCT-A"));

        assertEquals(new BigDecimal("7"), result.get("PRODUCT-A").availableQuantity());
        assertEquals(new BigDecimal("3"), result.get("PRODUCT-A").reservedQuantity());
        verify(reserved).activeReserved(eq("MERCHANT-A"), eq(List.of("STORE-A")), eq(List.of("PRODUCT-A")));
    }
}
