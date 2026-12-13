package com.posadvance.platform.order.internal.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateOrderItemRequest {

    @NotBlank(message = "variantId không được để trống")
    private String variantId;

    @NotNull(message = "quantity không được để trống")
    @Positive(message = "quantity phải lớn hơn 0")
    private BigDecimal quantity;

    /** Stable server quote line reference, never a source of tax/price authority. */
    private java.util.UUID taxLineId;

    public CreateOrderItemRequest(String variantId, BigDecimal quantity) {
        this(variantId, quantity, null);
    }
}
