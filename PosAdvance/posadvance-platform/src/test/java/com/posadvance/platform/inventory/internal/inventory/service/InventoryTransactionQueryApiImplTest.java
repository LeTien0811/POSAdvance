package com.posadvance.platform.inventory.internal.inventory.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Dot 3B Commit 2a: EXISTS giao dich inventory, fallback
 * product-level cho uom (movement chua luu uom_code). NOT_RUN.
 */
class InventoryTransactionQueryApiImplTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final InventoryTransactionQueryApiImpl api =
            new InventoryTransactionQueryApiImpl(jdbc);

    @Test
    void blankInputsFailClosedWithoutSql() {
        assertFalse(api.hasAnyTransactionForProduct(null, "p1"));
        assertFalse(api.hasAnyTransactionForProductUom("m1", "p1", ""));
        assertEquals(0L, api.countInventoryDependencies("m1", " "));
        verify(jdbc, never()).queryForObject(anyString(), any(Class.class), any(Object[].class));
    }

    @Test
    void productUomFallsBackToProductLevel() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(Object[].class)))
                .thenReturn(true);
        assertTrue(api.hasAnyTransactionForProductUom("m1", "p1", "THUNG"));
        verify(jdbc).queryForObject(anyString(), eq(Boolean.class), any(Object[].class));
    }
}
