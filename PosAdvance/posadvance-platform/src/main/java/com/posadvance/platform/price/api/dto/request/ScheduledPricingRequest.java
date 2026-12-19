package com.posadvance.platform.price.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.posadvance.platform.price.internal.enums.CostPricingMethod;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;


@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduledPricingRequest {

    private String storeId;

    @NotBlank(message = "Mã sản phẩm Merchant (merchantProductId) không được để trống")
    private String merchantProductId;

    private PricingMode pricingMode;

    @PositiveOrZero(message = "Giá lịch không được âm (giá 0 hợp lệ)")
    private BigDecimal baseSalePrice;

    private CostPricingMethod costPricingMethod;

    private BigDecimal costPricingValue;

    private BigDecimal roundingIncrement;

    @NotNull(message = "Thời điểm bắt đầu (startsAt) không được để trống")
    private LocalDateTime startsAt;

    @NotNull(message = "Thời điểm kết thúc (endsAt) không được để trống")
    private LocalDateTime endsAt;

    private PricingStatus status;

    /** Đơn vị bán của lịch giá (Đợt 4); bỏ trống = đơn vị cơ sở. */
    private String unitCode;
}
