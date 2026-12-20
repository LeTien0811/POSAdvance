package com.posadvance.platform.inventory.api.dto;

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

    /** Snapshot don vi ban cua dong tra hang (6A-5a); quantity la so co so. */
    private String unitCode;
    private BigDecimal transactionQuantity;
    private BigDecimal conversionRate;
    private String baseUnitCode;
}
