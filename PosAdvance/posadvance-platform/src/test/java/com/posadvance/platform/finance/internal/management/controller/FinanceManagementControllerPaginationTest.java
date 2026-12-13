package com.posadvance.platform.finance.internal.management.controller;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression lock (test source only, NOT RUN): finance read APIs must bound
 * paging and allowlist sort fields instead of passing arbitrary sortBy/size
 * straight to the repository (unbounded query / property-reference 500).
 */
class FinanceManagementControllerPaginationTest {

    @Test
    void validSortKeepsFieldAndAddsUniqueTieBreaker() {
        var pageable = FinanceManagementController.paymentPageable(0, 10, "amount", "ASC");
        assertEquals(0, pageable.getPageNumber());
        assertEquals(10, pageable.getPageSize());
        assertEquals(Sort.Direction.ASC, pageable.getSort().getOrderFor("amount").getDirection());
        assertNotNull(pageable.getSort().getOrderFor("id"));
    }

    @Test
    void blankSortDefaultsToCreatedAtDesc() {
        var pageable = FinanceManagementController.paymentPageable(1, 100, " ", null);
        assertEquals(Sort.Direction.DESC, pageable.getSort().getOrderFor("createdAt").getDirection());
    }

    @Test
    void arbitrarySortFieldIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> FinanceManagementController.paymentPageable(0, 10, "merchantId;drop", "DESC"));
        assertThrows(IllegalArgumentException.class,
                () -> FinanceManagementController.paymentPageable(0, 10, "joinedAt", "DESC"));
    }

    @Test
    void invalidDirectionAndBoundsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> FinanceManagementController.paymentPageable(0, 10, "createdAt", "sideways"));
        assertThrows(IllegalArgumentException.class,
                () -> FinanceManagementController.paymentPageable(-1, 10, "createdAt", "DESC"));
        assertThrows(IllegalArgumentException.class,
                () -> FinanceManagementController.paymentPageable(0, 0, "createdAt", "DESC"));
        assertThrows(IllegalArgumentException.class,
                () -> FinanceManagementController.paymentPageable(0, 101, "createdAt", "DESC"));
        assertThrows(IllegalArgumentException.class,
                () -> FinanceManagementController.paymentPageable(0, 100000, "createdAt", "DESC"));
    }
}
