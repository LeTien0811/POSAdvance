package com.posadvance.platform.order.internal.salesreturn.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RefundAllocationPlanner6A5bTest {
    private static RefundAllocationPlanner.Original original(int seq, String method,
            String amount, String prior) {
        return new RefundAllocationPlanner.Original(UUID.randomUUID(), seq, method,
                new BigDecimal(amount), new BigDecimal(prior));
    }

    @Test
    void debtAdjustedBeforeCashForCombinedOrder() {
        var plan = RefundAllocationPlanner.plan(new BigDecimal("50"), List.of(
                original(1, "CASH", "60", "0"),
                original(2, "DEBT", "40", "0")));
        assertEquals(2, plan.size());
        assertEquals("CASH", plan.get(0).refundMethod());
        assertEquals(0, new BigDecimal("10").compareTo(plan.get(0).amount()));
        assertEquals("DEBT_ADJUSTMENT", plan.get(1).refundMethod());
        assertEquals(0, new BigDecimal("40").compareTo(plan.get(1).amount()));
    }

    @Test
    void partialReturnRespectsPriorRefundedPerOriginalPart() {
        var plan = RefundAllocationPlanner.plan(new BigDecimal("30"), List.of(
                original(1, "CASH", "60", "10"),
                original(2, "DEBT", "40", "40")));
        assertEquals(1, plan.size());
        assertEquals("CASH", plan.get(0).refundMethod());
        assertEquals(0, new BigDecimal("30").compareTo(plan.get(0).amount()));
    }

    @Test
    void cashAndTransferSplitProportionallyWithExactTotal() {
        var plan = RefundAllocationPlanner.plan(new BigDecimal("33.3333"), List.of(
                original(1, "CASH", "70", "0"),
                original(2, "MANUAL_TRANSFER", "30", "0")));
        BigDecimal sum = plan.stream().map(RefundAllocationPlanner.Planned::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("33.3333").compareTo(sum));
        assertEquals("MANUAL_BANK_TRANSFER", plan.get(1).refundMethod());
    }

    @Test
    void exceedsOriginalPaymentBlocked() {
        var ex = assertThrows(RuntimeException.class, () ->
                RefundAllocationPlanner.plan(new BigDecimal("101"), List.of(
                        original(1, "CASH", "60", "0"),
                        original(2, "DEBT", "40", "0"))));
        assertTrue(ex.getMessage().contains("REFUND_EXCEEDS_ORIGINAL_PAYMENT"));
    }

    @Test
    void legacyTransferMapsToManualBankRefund() {
        var plan = RefundAllocationPlanner.plan(new BigDecimal("20"), List.of(
                new RefundAllocationPlanner.Original(null, 1, "BANK_TRANSFER",
                        new BigDecimal("100"), BigDecimal.ZERO)));
        assertEquals("MANUAL_BANK_TRANSFER", plan.get(0).refundMethod());
        assertNull(plan.get(0).allocationId());
    }
}
