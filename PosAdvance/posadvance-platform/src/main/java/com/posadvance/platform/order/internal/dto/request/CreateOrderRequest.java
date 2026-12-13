package com.posadvance.platform.order.internal.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateOrderRequest {

    @NotBlank(message = "storeId không được để trống")
    private String storeId;

    private String customerId;

    private String idempotencyKey;

    /** Reserved opt-in binding. Current execution gate rejects tax checkout until legal prerequisites exist. */
    @Valid
    private com.posadvance.platform.accounting.api.tax.TaxCheckoutReference taxCheckout;

    @NotBlank(message = "paymentMethod không được để trống")
    private String paymentMethod;

    @NotEmpty(message = "Danh sách sản phẩm items không được để trống")
    @Valid
    private List<CreateOrderItemRequest> items;
}
