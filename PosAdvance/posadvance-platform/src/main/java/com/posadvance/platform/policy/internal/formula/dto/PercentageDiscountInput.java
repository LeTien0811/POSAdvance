package com.posadvance.platform.policy.internal.formula.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Dữ liệu facts đầu vào cho công thức PERCENTAGE_DISCOUNT.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PercentageDiscountInput implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("originalPrice")
    private BigDecimal originalPrice;

    @JsonProperty("requestedDiscountPercent")
    private BigDecimal requestedDiscountPercent;

    public BigDecimal getOriginalPrice() {
        return originalPrice;
    }

    public void setOriginalPrice(BigDecimal originalPrice) {
        this.originalPrice = originalPrice;
    }

    public BigDecimal getRequestedDiscountPercent() {
        return requestedDiscountPercent;
    }

    public void setRequestedDiscountPercent(BigDecimal requestedDiscountPercent) {
        this.requestedDiscountPercent = requestedDiscountPercent;
    }
}
