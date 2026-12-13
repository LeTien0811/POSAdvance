package com.posadvance.platform.order.internal.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderResponse {
    private String inventoryFulfillmentMode;
    private String inventoryFulfillmentStatus;
    private UUID reservationId;
    private String inventoryFulfillmentError;
    public OrderResponse(UUID id,String store,String code,String cashier,BigDecimal total,String method,String status,String returnStatus,LocalDateTime created,String qr,List<OrderItemResponse> items){
        this.id=id;this.storeId=store;this.orderCode=code;this.cashierKeycloakUserId=cashier;this.totalAmount=total;this.paymentMethod=method;this.status=status;this.returnStatus=returnStatus;this.createdAt=created;this.qrCodeUrl=qr;this.items=items;
    }
    private UUID id;
    private String storeId;
    private String orderCode;
    private String cashierKeycloakUserId;
    private BigDecimal totalAmount;
    private String paymentMethod;
    private String status;
    private String returnStatus;
    private LocalDateTime createdAt;
    private String qrCodeUrl;
    private List<OrderItemResponse> items;
}
