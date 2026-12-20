package com.posadvance.platform.order.internal.dto.response;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Decimal strings preserve persisted precision across the JavaScript boundary. No COGS or provider secrets. */
public record OrderReceiptResponse(UUID orderId, String orderCode, String merchantId, String storeId,
        String storeName, String header, String footer, String presentationProvenance,
        @com.fasterxml.jackson.annotation.JsonFormat(shape=com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) LocalDateTime soldAt, String status, String paymentMethod, String currencyCode,
        String totalAmount, String orderDiscount, String vatAmount, String taxDisclosure,
        List<Line> items, List<String> warnings, List<Payment> payments,
        String taxCalculationMethod, String directTurnoverVatAmount) {
    public record Payment(String method, String amount, String reference) {}
    public OrderReceiptResponse(UUID orderId, String orderCode, String merchantId, String storeId,
            String storeName, String header, String footer, String presentationProvenance,
            LocalDateTime soldAt, String status, String paymentMethod, String currencyCode,
            String totalAmount, String orderDiscount, String vatAmount, String taxDisclosure,
            List<Line> items, List<String> warnings) {
        this(orderId, orderCode, merchantId, storeId, storeName, header, footer,
                presentationProvenance, soldAt, status, paymentMethod, currencyCode,
                totalAmount, orderDiscount, vatAmount, taxDisclosure, items, warnings, List.of(), null, null);
    }
    public record Line(UUID orderItemId, String name, String sku, String unit, String quantity,
            String unitPrice, String lineTotal, String allocatedDiscount, String vatAmount,
            String baseUnitPrice, String lineDiscountTotal, String directTurnoverVatAmount) {}
}
