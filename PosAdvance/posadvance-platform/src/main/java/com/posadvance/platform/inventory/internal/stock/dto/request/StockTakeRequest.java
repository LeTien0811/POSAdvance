package com.posadvance.platform.inventory.internal.stock.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.*;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTakeRequest {

    @NotBlank(message = "Mã chi nhánh (storeId) không được để trống")
    private String storeId;

    @NotBlank(message = "Số phiếu kiểm kê không được để trống")
    private String adjustmentNo;

    private String notes;

    @NotEmpty(message = "Danh sách mặt hàng kiểm kê không được để trống")
    @Valid
    private List<StockTakeItemRequest> items;
}
