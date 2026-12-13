package com.posadvance.platform.finance.api.dto;

import java.math.BigDecimal;

/**
 * Public command for initializing PayOS or cash payment.
 */
public record CreatePaymentCommand(
        String orderId,
        String merchantId,
        String storeId,
        BigDecimal amount,
        String paymentMethod,
        String description
) {
}
