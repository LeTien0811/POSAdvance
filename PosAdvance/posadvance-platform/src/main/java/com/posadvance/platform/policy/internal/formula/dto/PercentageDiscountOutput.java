package com.posadvance.platform.policy.internal.formula.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Kết quả tính toán của công thức PERCENTAGE_DISCOUNT.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PercentageDiscountOutput implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("originalPrice")
    private BigDecimal originalPrice;

    @JsonProperty("effectiveDiscountPercent")
    private BigDecimal effectiveDiscountPercent;

    @JsonProperty("discountAmount")
    private BigDecimal discountAmount;

    @JsonProperty("finalPrice")
    private BigDecimal finalPrice;

    public BigDecimal getOriginalPrice() {
        return originalPrice;
    }

    public void setOriginalPrice(BigDecimal originalPrice) {
        this.originalPrice = originalPrice;
    }

    public BigDecimal getEffectiveDiscountPercent() {
        return effectiveDiscountPercent;
    }

    public void setEffectiveDiscountPercent(BigDecimal effectiveDiscountPercent) {
        this.effectiveDiscountPercent = effectiveDiscountPercent;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public void setDiscountAmount(BigDecimal discountAmount) {
        this.discountAmount = discountAmount;
    }

    public BigDecimal getFinalPrice() {
        return finalPrice;
    }

    public void setFinalPrice(BigDecimal finalPrice) {
        this.finalPrice = finalPrice;
    }
}
