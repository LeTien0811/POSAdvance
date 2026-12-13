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
public class StockTransferItemRequest {

    @NotBlank(message = "Mã sản phẩm không được để trống")
    private String merchantProductId;

    @NotNull(message = "Số lượng điều chuyển không được để trống")
    @Positive(message = "Số lượng điều chuyển phải lớn hơn 0")
    private BigDecimal quantity;

    private String notes;
}
