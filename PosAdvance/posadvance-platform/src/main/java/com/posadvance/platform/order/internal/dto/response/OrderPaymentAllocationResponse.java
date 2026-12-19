package com.posadvance.platform.order.internal.dto.response;

import com.posadvance.platform.order.internal.entity.OrderPaymentAllocation;

import java.math.BigDecimal;
import java.util.UUID;

/** DTO phan bo thanh toan Dot 6 (6A-1b); noi vao OrderResponse o 6A-4 khi co writer. */
public record OrderPaymentAllocationResponse(
        UUID id,
        String paymentMethod,
        BigDecimal amount,
        Integer sequenceNo,
        String reference) {

    public static OrderPaymentAllocationResponse from(OrderPaymentAllocation allocation) {
        return new OrderPaymentAllocationResponse(
                allocation.getId(),
                allocation.getPaymentMethod() == null ? null : allocation.getPaymentMethod().name(),
                allocation.getAmount(),
                allocation.getSequenceNo(),
                allocation.getReference());
    }
}
