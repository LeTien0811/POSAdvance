package com.posadvance.platform.finance.api.query;

import java.math.BigDecimal;
import java.time.Instant;

/** Finance-owned, read-only evidence needed for payment display/reconciliation.
 * No Order entity, lifecycle command or Order module type crosses this port. */
public record PaymentOrderSnapshot(String orderId,String merchantId,String storeId,BigDecimal totalAmount,
        String status,Instant createdAt,String orderCode,String paymentMethod,String paymentReference,String cashierKeycloakUserId,String currencyCode) {
    public PaymentOrderSnapshot(String id,String merchant,String store,BigDecimal amount,String status,Instant created,String code,String method,String reference,String cashier) {
        this(id,merchant,store,amount,status,created,code,method,reference,cashier,null);
    }
    public PaymentOrderSnapshot(String id,String merchant,String store,BigDecimal amount,String status,Instant created,String code,String method,String reference) {
        this(id,merchant,store,amount,status,created,code,method,reference,null);
    }
    public PaymentOrderSnapshot(String id,String merchant,String store,BigDecimal amount,String status,Instant created,String code,String method) {
        this(id,merchant,store,amount,status,created,code,method,null);
    }
    public PaymentOrderSnapshot(String id,String merchant,String store,BigDecimal amount,String status,Instant created) {
        this(id,merchant,store,amount,status,created,null,null,null);
    }
    public PaymentOrderSnapshot(String id,String merchant,String store,BigDecimal amount,String status,Instant created,String code) {
        this(id,merchant,store,amount,status,created,code,null,null);
    }
}
