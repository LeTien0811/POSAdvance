package com.posadvance.platform.finance.api.query;

import java.math.BigDecimal;
import java.sql.Timestamp;

/** Primitive-only report projection. No domain entities or internal Finance DTO/enums. */
public record PaymentReconciliationRow(String orderId,String orderCode,String storeId,BigDecimal orderAmount,
        String orderStatus,String transactionId,BigDecimal transactionAmount,String transactionStatus,
        String paymentMethod,Long payosOrderCode,BigDecimal difference,String reconciliationStatus,Timestamp occurredAt) {}
