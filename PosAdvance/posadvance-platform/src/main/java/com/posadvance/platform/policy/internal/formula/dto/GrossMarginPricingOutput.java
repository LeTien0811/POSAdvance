package com.posadvance.platform.policy.internal.formula.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Kết quả tính toán của công thức GROSS_MARGIN_PRICING.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GrossMarginPricingOutput implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("costPrice")
    private BigDecimal costPrice;

    @JsonProperty("effectiveGrossMarginPercent")
    private BigDecimal effectiveGrossMarginPercent;

    @JsonProperty("recommendedSellingPrice")
    private BigDecimal recommendedSellingPrice;

    @JsonProperty("grossProfit")
    private BigDecimal grossProfit;

    public BigDecimal getCostPrice() {
        return costPrice;
    }

    public void setCostPrice(BigDecimal costPrice) {
        this.costPrice = costPrice;
    }

    public BigDecimal getEffectiveGrossMarginPercent() {
        return effectiveGrossMarginPercent;
    }

    public void setEffectiveGrossMarginPercent(BigDecimal effectiveGrossMarginPercent) {
        this.effectiveGrossMarginPercent = effectiveGrossMarginPercent;
    }

    public BigDecimal getRecommendedSellingPrice() {
        return recommendedSellingPrice;
    }

    public void setRecommendedSellingPrice(BigDecimal recommendedSellingPrice) {
        this.recommendedSellingPrice = recommendedSellingPrice;
    }

    public BigDecimal getGrossProfit() {
        return grossProfit;
    }

    public void setGrossProfit(BigDecimal grossProfit) {
        this.grossProfit = grossProfit;
    }
}
