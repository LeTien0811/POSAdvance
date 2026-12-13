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
public class SmartPickingRequest {

    @NotBlank(message = "storeId không được để trống")
    private String storeId;

    @NotBlank(message = "merchantProductId không được để trống")
    private String merchantProductId;

    @NotNull(message = "requestedQty không được để trống")
    @Positive(message = "requestedQty phải lớn hơn 0")
    private BigDecimal requestedQty;

    @Builder.Default
    private String policy = "FEFO";

    private String orderId;
}
