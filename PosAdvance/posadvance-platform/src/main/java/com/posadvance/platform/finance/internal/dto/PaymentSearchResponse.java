package com.posadvance.platform.finance.internal.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.UUID;

/** Stable legacy payment-list fields, without returning a managed persistence entity. */
public record PaymentSearchResponse(UUID id,String storeId,String orderId,BigDecimal amount,
        String paymentMethod,String status,Timestamp createdAt,Long payosOrderCode) {
    @JsonProperty("storeID") public String legacyStoreID() { return storeId; }
    public static PaymentSearchResponse from(PaymentTransaction p) {
        return new PaymentSearchResponse(p.getId(),p.getStoreId(),p.getOrderId(),p.getAmount(),
                p.getPaymentMethod(),p.getStatus(),p.getCreatedAt(),p.getPayosOrderCode());
    }
}
