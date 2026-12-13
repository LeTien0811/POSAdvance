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
}
