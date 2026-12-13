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
public class StockTransferRequest {

    @NotBlank(message = "Chi nhánh xuất (fromStoreId) không được để trống")
    private String fromStoreId;

    @NotBlank(message = "Chi nhánh nhận (toStoreId) không được để trống")
    private String toStoreId;

    @NotBlank(message = "Số phiếu điều chuyển không được để trống")
    private String transferNo;

    private String notes;

    @NotEmpty(message = "Danh sách mặt hàng điều chuyển không được để trống")
    @Valid
    private List<StockTransferItemRequest> items;
}
