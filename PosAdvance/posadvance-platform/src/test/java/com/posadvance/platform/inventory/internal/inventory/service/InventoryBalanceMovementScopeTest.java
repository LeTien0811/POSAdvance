package com.posadvance.platform.inventory.internal.inventory.service;

import com.posadvance.platform.catalog.api.CatalogApi;
import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Cross-tenant / invalid-input / pagination regression tests.
 * Written only; NOT RUN (execution needs Owner approval).
 */
class InventoryBalanceMovementScopeTest {

    private final InventoryBalanceRepository balances = mock(InventoryBalanceRepository.class);
    private final InventoryMovementRepository movements = mock(InventoryMovementRepository.class);
    private final CatalogApi catalog = mock(CatalogApi.class);

    // Consumer nay nhận ObjectProvider fail-closed (F-01): test cấp provider
    // trả mock CatalogApi, đúng cách Spring cấp bean thật khi đã có.
    @SuppressWarnings("unchecked")
    private final ObjectProvider<CatalogApi> catalogProvider = mock(ObjectProvider.class);
    private final InventoryBalanceService balanceService;
    private final InventoryMovementService movementService;

    InventoryBalanceMovementScopeTest() {
        when(catalogProvider.getIfUnique()).thenReturn(catalog);
        balanceService = new InventoryBalanceService(balances, catalogProvider);
        movementService = new InventoryMovementService(movements, catalogProvider);
    }

    @Test
    void getOrCreateBalanceUsesMerchantScopedLookup() {
        InventoryBalance existing = InventoryBalance.builder()
                .merchantId("m1").storeId("s1").merchantProductId("p1").build();
        when(balances.findByMerchantIdAndStoreIdAndMerchantProductId("m1", "s1", "p1"))
                .thenReturn(Optional.of(existing));
        assertEquals(existing, balanceService.getOrCreateBalance("m1", "s1", "p1"));
        // Cross-tenant guard: unscoped store/product lookup must never be used.
        verify(balances, never()).findByStoreIdAndMerchantProductId(any(), any());
    }

    @Test
    void getOrCreateBalanceRejectsBlankScope() {
        assertThrows(IllegalArgumentException.class,
                () -> balanceService.getOrCreateBalance(" ", "s1", "p1"));
        assertThrows(IllegalArgumentException.class,
                () -> balanceService.getOrCreateBalance("m1", null, "p1"));
    }

    @Test
    void getBalancesClampsSizeAndSortsStably() {
        when(balances.findByMerchantId(eq("m1"), any()))
                .thenReturn(new PageImpl<>(List.of()));
        try (MockedStatic<SecurityUtils> sec = mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentMerchantId).thenReturn("m1");
            balanceService.getBalances(null, PageRequest.of(0, 500));
        }
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(balances).findByMerchantId(eq("m1"), captor.capture());
        assertEquals(100, captor.getValue().getPageSize());
        assertEquals("storeId", captor.getValue().getSort().iterator().next().getProperty());
    }

    @Test
    void nullMerchantIsDeniedNotNpe() {
        try (MockedStatic<SecurityUtils> sec = mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentMerchantId).thenReturn(null);
            assertThrows(AccessDeniedException.class,
                    () -> movementService.searchMovements(null, null, null, null, null, PageRequest.of(0, 20)));
            assertThrows(AccessDeniedException.class,
                    () -> balanceService.getBalances(null, PageRequest.of(0, 20)));
        }
    }

    @Test
    void movementSearchRejectsInvertedDateRange() {
        try (MockedStatic<SecurityUtils> sec = mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentMerchantId).thenReturn("m1");
            assertThrows(IllegalArgumentException.class, () -> movementService.searchMovements(
                    null, null, null,
                    LocalDateTime.of(2026, 12, 12, 0, 0),
                    LocalDateTime.of(2026, 12, 11, 0, 0),
                    PageRequest.of(0, 20)));
        }
    }

    private InventoryMovement movement(String merchantId, String key) {
        return InventoryMovement.builder()
                .merchantId(merchantId).storeId("s1").merchantProductId("p1")
                .movementType(MovementType.SALE).quantityDelta(BigDecimal.ONE.negate())
                .sourceType("POS_SALE").sourceId("o1")
                .occurredAt(LocalDateTime.of(2026, 12, 12, 0, 0))
                .idempotencyKey(key).build();
    }

    @Test
    void recordMovementRejectsMissingIdempotencyKey() {
        assertThrows(IllegalArgumentException.class,
                () -> movementService.recordMovement(movement("m1", " ")));
        verify(movements, never()).save(any());
    }

    @Test
    void idempotencyKeyReuseAcrossTenantIsConflict() {
        when(movements.findByIdempotencyKey("k1")).thenReturn(Optional.of(movement("m-other", "k1")));
        assertThrows(IllegalStateException.class,
                () -> movementService.recordMovement(movement("m1", "k1")));
        verify(movements, never()).save(any());
    }

    @Test
    void idempotentReplaySameScopeReturnsExistingWithoutSave() {
        InventoryMovement existing = movement("m1", "k1");
        when(movements.findByIdempotencyKey("k1")).thenReturn(Optional.of(existing));
        assertEquals(existing, movementService.recordMovement(movement("m1", "k1")));
        verify(movements, never()).save(any());
    }

    @Test
    void missingCatalogBeanFailsClosedWith503NotFakeData() {
        // BLOCKED_DECISION F-01: thiếu bean CatalogApi phải dừng 503 rõ ràng
        // tại điểm dùng, không NullPointerException và không dữ liệu giả.
        @SuppressWarnings("unchecked")
        ObjectProvider<CatalogApi> emptyProvider = mock(ObjectProvider.class);
        when(emptyProvider.getIfUnique()).thenReturn(null);
        InventoryBalanceService service = new InventoryBalanceService(balances, emptyProvider);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resolveTrackingMode("m1", "s1", "p1"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertEquals("CATALOG_PROVIDER_UNAVAILABLE", ex.getMessage());
    }
}
