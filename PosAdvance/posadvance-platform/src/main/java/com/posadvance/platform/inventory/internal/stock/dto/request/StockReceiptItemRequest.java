package com.posadvance.platform.inventory.internal.stock.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockReceiptItemRequest {

    @NotBlank(message = "Mã sản phẩm không được để trống")
    private String merchantProductId;

    @NotNull(message = "Số lượng nhập không được để trống")
    @Positive(message = "Số lượng nhập phải lớn hơn 0")
    private BigDecimal quantityReceived;

    @NotNull(message = "Đơn giá nhập không được để trống")
    @PositiveOrZero(message = "Đơn giá nhập không được âm")
    private BigDecimal unitCost;

    private String notes;

    // Don vi giao dich (6A-6a): trong = don vi co so cua san pham.
    // quantityReceived/unitCost tinh theo don vi nay; Backend quy doi baseQty.
    private String unitCode;

    // Thong tin lo (6A-6a): bat buoc lotCode voi hang BATCH/LOT_TRACKED,
    // khong duoc khai voi hang TRACKED thuong.
    private String lotCode;
    private LocalDateTime manufacturedAt;
    private LocalDateTime expiryAt;
}
