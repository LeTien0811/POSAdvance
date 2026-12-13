package com.posadvance.platform.inventory.internal.stock.dto.request;

import com.posadvance.platform.inventory.internal.stock.enums.StockIssueType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockIssueRequest {

    @NotBlank(message = "Mã chi nhánh (storeId) không được để trống")
    private String storeId;

    @NotBlank(message = "Số phiếu xuất không được để trống")
    private String voucherNo;

    @NotNull(message = "Loại phiếu xuất không được để trống")
    private StockIssueType issueType;

    private String notes;

    @NotEmpty(message = "Danh sách mặt hàng xuất không được để trống")
    @Valid
    private List<StockIssueItemRequest> items;
}
