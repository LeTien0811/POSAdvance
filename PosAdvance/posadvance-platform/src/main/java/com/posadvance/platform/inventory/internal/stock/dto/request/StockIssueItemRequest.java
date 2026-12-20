package com.posadvance.platform.inventory.internal.stock.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockIssueItemRequest {

    @NotBlank(message = "Mã sản phẩm không được để trống")
    private String merchantProductId;

    @NotNull(message = "Số lượng xuất không được để trống")
    @Positive(message = "Số lượng xuất phải lớn hơn 0")
    private BigDecimal quantityIssued;

    private String reason;

    // 6A-6c: don vi giao dich (trong = co so) + lo chi dinh tuy chon.
    private String unitCode;
    private String lotCode;
}
