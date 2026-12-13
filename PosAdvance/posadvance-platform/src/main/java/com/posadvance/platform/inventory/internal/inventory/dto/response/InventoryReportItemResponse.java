package com.posadvance.platform.inventory.internal.inventory.dto.response;

import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventoryReportItemResponse {

    private String merchantProductId;
    private String productName;
    private String sku;
    private String unitCode;

    // Tồn đầu kỳ
    private BigDecimal openingQty;

    // Các biến động tăng trong kỳ
    private BigDecimal receiptQty;
    private BigDecimal transferInQty;
    private BigDecimal saleReturnQty;
    private BigDecimal adjustmentInQty;

    // Các biến động giảm trong kỳ
    private BigDecimal saleQty;
    private BigDecimal transferOutQty;
    private BigDecimal damageQty;
    private BigDecimal adjustmentOutQty;

    // Tồn cuối kỳ tính toán: opening + in - out
    private BigDecimal closingQty;

    // Tồn trên sổ thực tế hiện tại
    private BigDecimal currentOnHandQty;

    // Chênh lệch đối soát
    private BigDecimal discrepancy;
}
