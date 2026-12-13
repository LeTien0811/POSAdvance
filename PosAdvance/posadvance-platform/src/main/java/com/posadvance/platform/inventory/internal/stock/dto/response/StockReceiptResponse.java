package com.posadvance.platform.inventory.internal.stock.dto.response;

import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.enums.StockReceiptType;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockReceiptResponse {

    private String id;
    private String merchantId;
    private String storeId;
    private String receiptNo;
    private StockReceiptType receiptType;
    private String supplierName;
    private String supplierTaxCode;
    private String supplierInvoiceNumber;
    private LocalDate supplierInvoiceDate;
    private StockDocumentStatus status;
    private BigDecimal totalAmount;
    private String notes;
    private String createdByMembershipId;
    private String postedByMembershipId;
    private LocalDateTime receivedAt;
    private LocalDateTime postedAt;
    private LocalDateTime createdAt;
    private List<StockReceiptItemResponse> items;
}
