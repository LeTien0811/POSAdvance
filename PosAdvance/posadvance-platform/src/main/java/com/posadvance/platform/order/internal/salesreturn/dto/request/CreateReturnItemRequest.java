package com.posadvance.platform.order.internal.salesreturn.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateReturnItemRequest {

    @NotNull(message = "orderItemId không được để trống")
    private UUID orderItemId;

    @NotNull(message = "requestedQty không được để trống")
    @DecimalMin(value = "0.0001", message = "requestedQty phải lớn hơn 0")
    private BigDecimal requestedQty;

    private String merchantProductId;

    private String lotId;
}
