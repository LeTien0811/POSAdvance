package com.posadvance.platform.price.api.dto.management;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;

public record BulkPriceAdjustmentRequest(
        @NotBlank(message = "Phạm vi áp dụng (scope) không được để trống")
        String scope, // "MERCHANT" or "STORE"

        String storeId, // required if scope == STORE

        @NotNull(message = "Loại điều chỉnh giá không được để trống")
        BulkAdjustmentType adjustmentType,

        @NotNull(message = "Giá trị điều chỉnh không được để trống")
        @DecimalMin(value = "0.0001", message = "Giá trị điều chỉnh phải lớn hơn 0")
        BigDecimal adjustmentValue,

        BulkRoundingMode roundingMode,

        @NotEmpty(message = "Danh sách sản phẩm không được rỗng")
        List<String> productIds,

        String reason
) {
    public BulkPriceAdjustmentRequest {
        if (roundingMode == null) {
            roundingMode = BulkRoundingMode.NONE;
        }
    }
}

