package com.posadvance.platform.inventory.internal.stock.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTakeItemRequest {

    @NotBlank(message = "Mã sản phẩm không được để trống")
    private String merchantProductId;

    @NotNull(message = "Số lượng thực tế không được để trống")
    @PositiveOrZero(message = "Số lượng thực tế không được âm")
    private BigDecimal actualQuantity;

    private String reason;

    // 6A-6c: actualQuantity theo don vi giao dich (trong = co so);
    // lotCode chi dinh lo kiem (bat buoc khi dieu chinh tang hang theo lo).
    private String unitCode;
    private String lotCode;
}
