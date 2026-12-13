package com.posadvance.platform.inventory.internal.inventory.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PosSaleRevertRequest {

    @NotBlank(message = "Mã đơn hàng không được để trống")
    private String orderId;

    private String merchantId;

    @NotBlank(message = "Mã chi nhánh (storeId) không được để trống")
    private String storeId;

    @NotBlank(message = "Idempotency key không được để trống")
    private String idempotencyKey;

    private String reason;

    @Valid
    private List<PosSaleDeductItemRequest> items;

    private List<com.posadvance.platform.inventory.api.dto.LotAllocationResultDto> lotAllocations;
}
