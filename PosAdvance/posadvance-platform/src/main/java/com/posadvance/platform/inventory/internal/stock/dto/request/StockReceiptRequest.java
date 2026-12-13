package com.posadvance.platform.inventory.internal.stock.dto.request;

import com.posadvance.platform.inventory.internal.stock.enums.StockReceiptType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockReceiptRequest {

    @NotBlank(message = "Mã chi nhánh (storeId) không được để trống")
    private String storeId;

    @NotBlank(message = "Số phiếu nhập không được để trống")
    private String receiptNo;

    @NotNull(message = "Loại phiếu nhập không được để trống")
    private StockReceiptType receiptType;

    private String supplierName;

    private String supplierTaxCode;

    private String supplierInvoiceNumber;

    private LocalDate supplierInvoiceDate;

    private String notes;

    private LocalDateTime receivedAt;

    @NotEmpty(message = "Danh sách mặt hàng nhập không được để trống")
    @Valid
    private List<StockReceiptItemRequest> items;
}
