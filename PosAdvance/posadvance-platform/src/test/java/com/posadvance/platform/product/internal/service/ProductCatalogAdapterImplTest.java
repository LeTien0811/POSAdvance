package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductConfigurationSnapshotRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductCatalogAdapterImplTest {
    @Test void lockTrackingTenantScopedAndModeFromAssignment() {
        var query = mock(MerchantProductQueryApi.class);
        var assignments = mock(MerchantProductAssignmentRepository.class);
        var merchant = mock(MerchantQueryApi.class);
        when(merchant.isStoreActive("m1", "s1")).thenReturn(true);
        when(assignments.lockByMerchantIdAndProductIdIn("m1", List.of("p1")))
                .thenReturn(List.of(MerchantProductAssignment.builder()
                        .merchantId("m1").productId("p1").trackInventory(true).build()));
        var adapter = new ProductCatalogAdapterImpl(query, assignments,
                mock(ProductRepository.class), mock(ProductConfigurationSnapshotRepository.class), merchant);
        assertEquals(InventoryTrackingMode.TRACKED,
                adapter.lockTracking("m1", "s1", List.of("p1")).get("p1"));
    }

    @Test void enabledAtStoreFalseForForeignStore() {
        var merchant = mock(MerchantQueryApi.class);
        when(merchant.findStoreById("sX")).thenReturn(Optional.of(
                new StoreQueryDto("sX", "mOther", "Store", "ACTIVE")));
        when(merchant.isStoreActive("mOther", "sX")).thenReturn(false);
        var adapter = new ProductCatalogAdapterImpl(mock(MerchantProductQueryApi.class),
                mock(MerchantProductAssignmentRepository.class), mock(ProductRepository.class),
                mock(ProductConfigurationSnapshotRepository.class), merchant);
        assertFalse(adapter.checkProductsEnabledAtStore("sX", List.of("p1")).get("p1"));
    }
}
