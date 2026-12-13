package com.posadvance.platform.policy.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Ngữ cảnh tính toán thuần túy của Formula (PM-08).
 * Cung cấp currency, unit, scale, roundingMode và mốc thời gian áp dụng (effectiveAt).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FormulaContext implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("currency")
    @Builder.Default
    private String currency = "VND";

    @JsonProperty("unit")
    private String unit;

    @JsonProperty("scale")
    @Builder.Default
    private int scale = 2;

    @JsonProperty("roundingMode")
    @Builder.Default
    private RoundingMode roundingMode = RoundingMode.HALF_UP;

    @JsonProperty("effectiveAt")
    @Builder.Default
    private Instant effectiveAt = Instant.now();

    public static FormulaContext defaultVnd() {
        return FormulaContext.builder()
                .currency("VND")
                .scale(0)
                .roundingMode(RoundingMode.HALF_UP)
                .effectiveAt(Instant.now())
                .build();
    }

    public static FormulaContext defaultRate() {
        return FormulaContext.builder()
                .unit("PERCENT")
                .scale(4)
                .roundingMode(RoundingMode.HALF_UP)
                .effectiveAt(Instant.now())
                .build();
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public int getScale() {
        return scale;
    }

    public void setScale(int scale) {
        this.scale = scale;
    }

    public RoundingMode getRoundingMode() {
        return roundingMode;
    }

    public void setRoundingMode(RoundingMode roundingMode) {
        this.roundingMode = roundingMode != null ? roundingMode : RoundingMode.HALF_UP;
    }

    public Instant getEffectiveAt() {
        return effectiveAt;
    }

    public void setEffectiveAt(Instant effectiveAt) {
        this.effectiveAt = effectiveAt != null ? effectiveAt : Instant.now();
    }
}
