package com.posadvance.platform.inventory.internal.inventory.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventoryReportQueryRequest {

    private String storeId;

    private String merchantProductId;

    @NotNull(message = "Từ thời điểm (fromDate) không được để trống")
    private LocalDateTime fromDate;

    @NotNull(message = "Đến thời điểm (toDate) không được để trống")
    private LocalDateTime toDate;
}
