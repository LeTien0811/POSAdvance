package com.posadvance.platform.price.api.dto.request;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromotionItemRequest {

    @NotBlank(message = "Mã sản phẩm Merchant (merchantProductId) không được để trống")
    private String merchantProductId;

    /**
     * Đơn vị bán áp dụng (Đợt 5 Commit 2b): bắt buộc tường minh mọi
     * item, cấm wildcard NULL; thiếu/rỗng trả 400
     * PROMOTION_UNIT_REQUIRED. Phải là đơn vị đang gắn ACTIVE trên
     * sản phẩm thuộc đúng Chuỗi Kinh Doanh (FOR SHARE khi ghi).
     */
    private String unitCode;

    @NotNull(message = "Phương thức tính giá khuyến mãi (pricingMethod) không được để trống")
    private PromotionPricingMethod pricingMethod;

    @NotNull(message = "Giá trị khuyến mãi (value) không được để trống")
    @DecimalMin(value = "0.0", message = "Giá trị khuyến mãi không được âm")
    private BigDecimal value;

    @Builder.Default
    @DecimalMin(value = "0.0001", message = "Số lượng tối thiểu (minQuantity) phải lớn hơn 0")
    private BigDecimal minQuantity = BigDecimal.ONE;
}
