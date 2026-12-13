package com.posadvance.platform.inventory.internal.inventory.dto.request;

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
public class PosSaleDeductItemRequest {

    private String orderItemId;

    @NotBlank(message = "Mã sản phẩm không được để trống")
    private String merchantProductId;

    @NotNull(message = "Số lượng trừ kho không được để trống")
    @Positive(message = "Số lượng trừ kho phải lớn hơn 0")
    private BigDecimal quantity;

    private BigDecimal unitCost;
}
