package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.exception.OrderInvalidStateException;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Order Agent regression lock (test source only, NOT RUN in this task).
 * Covers ORD-06/09 lifecycle guard and ORD-08 stable/bounded paging + LIKE escape.
 */
class OrderServiceImplGuardTest {

    private Order orderWith(OrderStatus status) {
        return Order.builder().id(UUID.randomUUID()).status(status).build();
    }

    @Test
    void terminalOrderIsNeverResurrected() {
        assertThrows(OrderInvalidStateException.class,
                () -> OrderServiceImpl.requireLegalTransition(orderWith(OrderStatus.CANCELLED), OrderStatus.PAID));
        assertThrows(OrderInvalidStateException.class,
                () -> OrderServiceImpl.requireLegalTransition(orderWith(OrderStatus.EXPIRED), OrderStatus.PAID));
        assertThrows(OrderInvalidStateException.class,
                () -> OrderServiceImpl.requireLegalTransition(orderWith(OrderStatus.COMPLETED), OrderStatus.CANCELLED));
    }

    @Test
    void legalAndSameStatusTransitionsPass() {
        assertDoesNotThrow(() -> OrderServiceImpl.requireLegalTransition(orderWith(OrderStatus.PENDING), OrderStatus.AWAITING_PAYMENT));
        assertDoesNotThrow(() -> OrderServiceImpl.requireLegalTransition(orderWith(OrderStatus.PAID), OrderStatus.PAID));
        assertThrows(IllegalArgumentException.class,
                () -> OrderServiceImpl.requireLegalTransition(orderWith(OrderStatus.PENDING), null));
    }

    @Test
    void pageableIsClampedAllowlistedAndStable() {
        Pageable p = OrderServiceImpl.normalizeOrderPageable(
                PageRequest.of(2, 500, Sort.by(Sort.Direction.ASC, "totalAmount")));
        assertEquals(100, p.getPageSize());
        assertEquals(2, p.getPageNumber());
        assertEquals("totalAmount", p.getSort().iterator().next().getProperty());
        assertTrue(p.getSort().stream().anyMatch(o -> o.getProperty().equals("id")), "unique tie-breaker required");

        Pageable dflt = OrderServiceImpl.normalizeOrderPageable(null);
        assertEquals(20, dflt.getPageSize());
        assertEquals("createdAt", dflt.getSort().iterator().next().getProperty());

        assertThrows(IllegalArgumentException.class, () -> OrderServiceImpl.normalizeOrderPageable(
                PageRequest.of(0, 20, Sort.by("merchantId"))));
    }

    @Test
    void keywordLikeWildcardsAreEscapedLiterally() {
        assertEquals("50\\%\\_off\\\\", OrderServiceImpl.escapeLikePattern("50%_off\\"));
        assertEquals("plain", OrderServiceImpl.escapeLikePattern("plain"));
    }
}
