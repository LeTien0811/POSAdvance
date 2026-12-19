package com.posadvance.platform.price.api.dto.response;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromotionItemResponse {
    private String id;
    private String promotionId;
    private String merchantProductId;
    /** Khóa sản phẩm canonical (cùng giá trị merchantProductId legacy). */
    private String productId;
    private String unitCode;
    private PromotionPricingMethod pricingMethod;
    private BigDecimal value;
    private BigDecimal minQuantity;
    private LocalDateTime createdAt;
}
