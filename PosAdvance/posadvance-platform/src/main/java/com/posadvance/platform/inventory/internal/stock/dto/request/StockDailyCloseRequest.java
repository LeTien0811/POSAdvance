package com.posadvance.platform.inventory.internal.stock.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockDailyCloseRequest {

    @NotBlank(message = "Mã chi nhánh (storeId) không được để trống")
    private String storeId;

    @NotNull(message = "Ngày chốt sổ (businessDate) không được để trống")
    private LocalDate businessDate;

    private String notes;
}
