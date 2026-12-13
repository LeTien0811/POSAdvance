package com.posadvance.platform.order.internal.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderItemResponse {
    private UUID configurationId;
    private String inventoryTrackingMode;
    private String costEvidenceStatus;
    private BigDecimal lineCogs;
    public OrderItemResponse(UUID id,String product,String sku,String name,String unit,BigDecimal qty,BigDecimal price,BigDecimal cogs,BigDecimal total){
        this.id=id;this.merchantProductId=product;this.sku=sku;this.productName=name;this.baseUnit=unit;this.quantity=qty;this.unitPrice=price;this.baseCogs=cogs;this.lineTotal=total;
    }
    private UUID id;
    private String merchantProductId;
    private String sku;
    private String productName;
    private String baseUnit;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    /** Snapshot cost per unit; multiply by quantity for the line cost. */
    private BigDecimal baseCogs;
    private BigDecimal lineTotal;
}
