package com.posadvance.platform.finance.api.query;
import java.util.*;
import java.time.Instant;
/** Authorized local read; no provider polling, no bank-settlement claim. */
public interface PaymentEvidenceReadApi {
    record Evidence(UUID paymentId,String orderId,String storeId,String amount,String method,String status,@com.fasterxml.jackson.annotation.JsonFormat(shape=com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Instant createdAt) {}
    List<Evidence> forOrders(String storeId,Collection<String> orderIds);
}
