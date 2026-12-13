package com.posadvance.platform.order.internal.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Local Order evidence after a retry/timeout; this does not assert provider settlement. */
public record OwnOrderPaymentStatusResponse(
        UUID orderId, String storeId, String cashierKeycloakUserId,
        String orderStatus, String paymentMethod, String totalAmount, String currencyCode,
        String evidenceSource, Instant observedAt,String inventoryFulfillmentMode,String inventoryFulfillmentStatus,UUID reservationId,String inventoryFulfillmentError) {
    public OwnOrderPaymentStatusResponse(UUID id,String store,String cashier,String status,String method,String total,String currency,String evidence,Instant observed){this(id,store,cashier,status,method,total,currency,evidence,observed,null,null,null,null);}
}
