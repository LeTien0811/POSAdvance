package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Khóa sort lịch sử audit: PromotionChangeAudit/PricingChangeAudit
 * khóa chính là auditId, không có property "id" — sort recentFirst
 * (createdAt + id) lọt xuống hai entity này gây 500
 * PropertyReferenceException khi xem chi tiết khuyến mãi (UAT
 * 2026-12-20).
 */
class PricePageablesTest {

    private static List<String> properties(Sort sort) {
        return sort.stream().map(Sort.Order::getProperty).toList();
    }

    @Test
    void auditRecentFirstSortsByCreatedAtDescThenAuditId() {
        Pageable pageable = PricePageables.auditRecentFirst(0, 10);

        assertEquals(List.of("createdAt", "auditId"), properties(pageable.getSort()));
        assertEquals(Sort.Direction.DESC,
                pageable.getSort().getOrderFor("createdAt").getDirection());
        assertFalse(properties(pageable.getSort()).contains("id"));
    }

    @Test
    void fixedSortReplacesCallerIdSortWithAuditSort() {
        // Đúng ca lỗi UAT: controller cũ truyền recentFirst (id).
        Pageable caller = PricePageables.recentFirst(2, 10);

        Pageable safe = PricePageables.fixedSort(caller, PricePageables.auditSort());

        assertEquals(2, safe.getPageNumber());
        assertEquals(10, safe.getPageSize());
        assertEquals(List.of("createdAt", "auditId"), properties(safe.getSort()));
    }

    @Test
    void fixedSortClampsPageAndSizeAndHandlesNull() {
        Pageable clamped = PricePageables.fixedSort(
                PageRequest.of(0, 500), PricePageables.auditSort());
        assertEquals(PricePageables.MAX_PAGE_SIZE, clamped.getPageSize());
        assertEquals(0, PricePageables.auditRecentFirst(-1, 10).getPageNumber());

        Pageable fallback = PricePageables.fixedSort(null, PricePageables.auditSort());
        assertEquals(0, fallback.getPageNumber());
        assertEquals(List.of("createdAt", "auditId"), properties(fallback.getSort()));
    }
}
