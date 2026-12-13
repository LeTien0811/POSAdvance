package com.posadvance.platform.policy.internal.formula.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Dữ liệu facts đầu vào cho công thức GROSS_MARGIN_PRICING.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GrossMarginPricingInput implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("costPrice")
    private BigDecimal costPrice;

    @JsonProperty("targetGrossMarginPercent")
    private BigDecimal targetGrossMarginPercent;

    public BigDecimal getCostPrice() {
        return costPrice;
    }

    public void setCostPrice(BigDecimal costPrice) {
        this.costPrice = costPrice;
    }

    public BigDecimal getTargetGrossMarginPercent() {
        return targetGrossMarginPercent;
    }

    public void setTargetGrossMarginPercent(BigDecimal targetGrossMarginPercent) {
        this.targetGrossMarginPercent = targetGrossMarginPercent;
    }
}
