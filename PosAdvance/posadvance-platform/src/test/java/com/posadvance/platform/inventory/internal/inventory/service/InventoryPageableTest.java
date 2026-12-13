package com.posadvance.platform.inventory.internal.inventory.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests written only; NOT RUN (execution needs Owner approval). */
class InventoryPageableTest {

    @Test
    void clampsPageAndSize() {
        var p = InventoryPageable.of(-3, 500);
        assertEquals(0, p.getPageNumber());
        assertEquals(100, p.getPageSize());
        assertEquals(1, InventoryPageable.of(0, 0).getPageSize());
        assertEquals(1, InventoryPageable.of(0, -5).getPageSize());
    }

    @Test
    void normalizeNullAndUnpagedUsesDefaultSort() {
        Sort sort = Sort.by(Sort.Order.asc("id"));
        var p = InventoryPageable.normalize(null, sort);
        assertEquals(0, p.getPageNumber());
        assertEquals(20, p.getPageSize());
        assertTrue(p.getSort().isSorted());
    }

    @Test
    void normalizeClampsOversizedPageable() {
        var p = InventoryPageable.normalize(PageRequest.of(2, 10_000), Sort.unsorted());
        assertEquals(2, p.getPageNumber());
        assertEquals(100, p.getPageSize());
    }
}
