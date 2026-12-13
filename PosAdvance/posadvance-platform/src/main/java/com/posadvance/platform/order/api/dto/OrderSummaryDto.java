package com.posadvance.platform.order.api.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Public DTO representing order summary.
 */
public record OrderSummaryDto(
        String orderId,
        String merchantId,
        String storeId,
        BigDecimal totalAmount,
        String status,
        Instant createdAt,
        String orderCode,
        String paymentMethod
) {
    public OrderSummaryDto(String orderId, String merchantId, String storeId, BigDecimal totalAmount, String status, Instant createdAt) {
        this(orderId, merchantId, storeId, totalAmount, status, createdAt, null, null);
    }

    public OrderSummaryDto(String orderId, String merchantId, String storeId, BigDecimal totalAmount, String status, Instant createdAt, String orderCode) {
        this(orderId, merchantId, storeId, totalAmount, status, createdAt, orderCode, null);
    }
}
