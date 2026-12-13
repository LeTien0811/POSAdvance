package com.posadvance.platform.policy.internal.formula.impl;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.spi.TypedFormula;
import com.posadvance.platform.policy.internal.formula.dto.GrossMarginPricingInput;
import com.posadvance.platform.policy.internal.formula.dto.GrossMarginPricingOutput;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Công thức tính giá bán theo biên lợi nhuận gộp V1 (PM-08).
 * Thuật toán:
 * - Áp sàn minMarginPercent từ Policy Parameter (MAX_FLOOR).
 * - effectiveGrossMarginPercent = max(targetGrossMarginPercent, minMarginPercent).
 * - marginFactor = 1 - (effectiveGrossMarginPercent / 100).
 * - recommendedSellingPrice = costPrice / marginFactor.
 * - grossProfit = recommendedSellingPrice - costPrice.
 */
@Component
@Slf4j
public class GrossMarginPricingFormulaV1 implements TypedFormula<GrossMarginPricingInput, GrossMarginPricingOutput> {

    public static final String CODE = "GROSS_MARGIN_PRICING";
    public static final int VERSION = 1;

    private static final FormulaKey KEY = new FormulaKey(CODE, VERSION);

    private static final FormulaDefinition DEFINITION = FormulaDefinition.builder()
            .key(KEY)
            .name("Công thức định giá theo biên lợi nhuận gộp V1")
            .description("Tính giá bán đề xuất đảm bảo đáp ứng mức sàn biên lợi nhuận gộp minMarginPercent của Policy")
            .supportedRuleTypes(Set.of("PRICING_MIN_GROSS_MARGIN_PERCENT"))
            .compatibleParameterSchemaVersions(Set.of(1))
            .requiredRuntimeFacts(Set.of("costPrice", "targetGrossMarginPercent"))
            .supportedCurrencies(Set.of("VND", "USD"))
            .supportedUnits(Set.of("PERCENT", "VND"))
            .defaultScale(0)
            .defaultRoundingMode(RoundingMode.HALF_UP)
            .build();

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public int version() {
        return VERSION;
    }

    @Override
    public FormulaDefinition definition() {
        return DEFINITION;
    }

    @Override
    public GrossMarginPricingOutput calculate(GrossMarginPricingInput input) {
        if (input == null || input.getCostPrice() == null || input.getTargetGrossMarginPercent() == null) {
            throw new BusinessException("Dữ liệu đầu vào của công thức định giá không hợp lệ", HttpStatus.BAD_REQUEST);
        }
        BigDecimal cost = input.getCostPrice();
        BigDecimal margin = input.getTargetGrossMarginPercent();

        if (cost.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Giá vốn không được âm", HttpStatus.BAD_REQUEST);
        }
        if (margin.compareTo(new BigDecimal("100")) >= 0) {
            throw new BusinessException("Biên lợi nhuận gộp phải nhỏ hơn 100%", HttpStatus.BAD_REQUEST);
        }

        BigDecimal marginFactor = BigDecimal.ONE.subtract(margin.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP));
        BigDecimal sellingPrice = cost.divide(marginFactor, 0, RoundingMode.HALF_UP);
        BigDecimal profit = sellingPrice.subtract(cost);

        return GrossMarginPricingOutput.builder()
                .costPrice(cost)
                .effectiveGrossMarginPercent(margin)
                .recommendedSellingPrice(sellingPrice)
                .grossProfit(profit)
                .build();
    }

    @Override
    public FormulaResult<GrossMarginPricingOutput> execute(
            FormulaExecutionInput<GrossMarginPricingInput> input,
            FormulaContext context) {

        if (input == null || input.getFacts() == null) {
            return FormulaResult.failure(KEY, "INVALID_FORMULA_INPUT", "Thiếu dữ liệu facts đầu vào");
        }

        GrossMarginPricingInput facts = input.getFacts();
        BigDecimal cost = facts.getCostPrice();
        BigDecimal targetMargin = facts.getTargetGrossMarginPercent();

        if (cost == null || targetMargin == null) {
            return FormulaResult.failure(KEY, "INVALID_NUMERIC_INPUT", "costPrice và targetGrossMarginPercent không được null");
        }

        if (cost.compareTo(BigDecimal.ZERO) < 0) {
            return FormulaResult.failure(KEY, "INVALID_NUMERIC_INPUT", "Giá vốn không được là số âm");
        }

        FormulaContext ctx = context != null ? context : FormulaContext.defaultVnd();

        // 1. Áp dụng ràng buộc sàn từ Policy: minMarginPercent
        BigDecimal minMargin = input.getDecimalParam("minMarginPercent");
        BigDecimal effectiveMargin = targetMargin;
        boolean floorApplied = false;

        if (minMargin != null && targetMargin.compareTo(minMargin) < 0) {
            effectiveMargin = minMargin;
            floorApplied = true;
        }

        if (effectiveMargin.compareTo(new BigDecimal("100")) >= 0) {
            return FormulaResult.failure(KEY, "DIVISION_BY_ZERO", "Biên lợi nhuận gộp (" + effectiveMargin + "%) phải nhỏ hơn 100%");
        }

        // 2. Tính hệ số margin factor = 1 - (margin / 100)
        BigDecimal marginFactor = BigDecimal.ONE.subtract(effectiveMargin.divide(BigDecimal.valueOf(100), 8, RoundingMode.HALF_UP));

        if (marginFactor.compareTo(BigDecimal.ZERO) <= 0) {
            return FormulaResult.failure(KEY, "DIVISION_BY_ZERO", "Hệ số biên lợi nhuận <= 0 không thể chia giá bán");
        }

        // 3. Giá bán đề xuất = cost / marginFactor
        BigDecimal sellingPrice = cost.divide(marginFactor, ctx.getScale(), ctx.getRoundingMode());
        BigDecimal profit = sellingPrice.subtract(cost);

        GrossMarginPricingOutput output = GrossMarginPricingOutput.builder()
                .costPrice(cost)
                .effectiveGrossMarginPercent(effectiveMargin)
                .recommendedSellingPrice(sellingPrice)
                .grossProfit(profit)
                .build();

        Map<String, Object> diagnostics = new LinkedHashMap<>();
        diagnostics.put("formulaKey", KEY.toString());
        diagnostics.put("costPrice", cost);
        diagnostics.put("targetMargin", targetMargin);
        diagnostics.put("effectiveMargin", effectiveMargin);
        diagnostics.put("policyFloorMinMargin", minMargin);
        diagnostics.put("floorApplied", floorApplied);
        diagnostics.put("marginFactor", marginFactor);
        diagnostics.put("recommendedPrice", sellingPrice);
        diagnostics.put("grossProfit", profit);
        diagnostics.put("currency", ctx.getCurrency());

        return FormulaResult.success(KEY, output, diagnostics);
    }
}
