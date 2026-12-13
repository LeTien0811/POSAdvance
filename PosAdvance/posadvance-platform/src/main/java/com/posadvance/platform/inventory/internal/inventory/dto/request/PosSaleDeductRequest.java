package com.posadvance.platform.inventory.internal.inventory.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PosSaleDeductRequest {

    @NotBlank(message = "Mã đơn hàng không được để trống")
    private String orderId;

    @NotBlank(message = "Mã chi nhánh (storeId) không được để trống")
    private String storeId;

    @NotBlank(message = "Idempotency key không được để trống")
    private String idempotencyKey;

    private LocalDateTime occurredAt;

    @NotEmpty(message = "Danh sách sản phẩm thanh toán không được để trống")
    @Valid
    private List<PosSaleDeductItemRequest> items;
}
