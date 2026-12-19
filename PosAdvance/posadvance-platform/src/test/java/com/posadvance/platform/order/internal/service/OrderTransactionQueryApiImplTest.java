package com.posadvance.platform.order.internal.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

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
 * Dot 3B Commit 2a: EXISTS giao dich order, fallback dong cu thieu
 * selling_unit, empty guard. Mock JdbcTemplate; NOT_RUN phia Muse.
 */
class OrderTransactionQueryApiImplTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final OrderTransactionQueryApiImpl api = new OrderTransactionQueryApiImpl(jdbc);

    @Test
    void blankInputsFailClosedWithoutSql() {
        assertFalse(api.hasAnyTransactionForProduct("", "p1"));
        assertFalse(api.hasAnyTransactionForProductUom("m1", "p1", " "));
        assertEquals(0L, api.countOrderItemsByUnitCode("m1", null));
        assertTrue(api.findReferencedConversionIds(List.of()).isEmpty());
        verify(jdbc, never()).queryForObject(anyString(), any(Class.class), any(Object[].class));
    }

    @Test
    void productUomExistsUsesLegacyFallbackSql() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    assertTrue(sql.contains("coalesce(trim(oi.selling_unit), '') = ''"));
                    assertTrue(sql.contains("o.merchant_id = ?"));
                    return true;
                });
        assertTrue(api.hasAnyTransactionForProductUom("m1", "p1", "THUNG"));
    }

    @Test
    void referencedConversionIdsBatch() {
        UUID id = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(UUID.class), any(Object[].class)))
                .thenReturn(List.of(id));
        assertEquals(java.util.Set.of(id), api.findReferencedConversionIds(List.of(id, id)));
    }
}
