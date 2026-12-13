package com.posadvance.platform.policy.internal.formula.impl;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.spi.TypedFormula;
import com.posadvance.platform.policy.internal.formula.dto.PercentageDiscountInput;
import com.posadvance.platform.policy.internal.formula.dto.PercentageDiscountOutput;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Công thức tính giảm giá theo phần trăm V1 (PM-08).
 * Thuật toán chuẩn:
 * - Áp trần maxPercent từ Policy Parameter (MIN_CAP).
 * - effectivePercent = min(requestedDiscountPercent, maxPercent).
 * - discountAmount = originalPrice * effectivePercent / 100 (làm tròn theo context).
 * - finalPrice = originalPrice - discountAmount.
 */
@Component
@Slf4j
public class PercentageDiscountFormulaV1 implements TypedFormula<PercentageDiscountInput, PercentageDiscountOutput> {

    public static final String CODE = "PERCENTAGE_DISCOUNT";
    public static final int VERSION = 1;

    private static final FormulaKey KEY = new FormulaKey(CODE, VERSION);

    private static final FormulaDefinition DEFINITION = FormulaDefinition.builder()
            .key(KEY)
            .name("Công thức giảm giá theo phần trăm chuẩn V1")
            .description("Tính toán giá trị giảm giá dựa trên tỷ lệ phần trăm yêu cầu và giới hạn trần maxPercent của Policy")
            .supportedRuleTypes(Set.of("PROMOTION_MAX_DISCOUNT_PERCENT"))
            .compatibleParameterSchemaVersions(Set.of(1))
            .requiredRuntimeFacts(Set.of("originalPrice", "requestedDiscountPercent"))
            .supportedCurrencies(Set.of("VND", "USD"))
            .supportedUnits(Set.of("PERCENT", "VND"))
            .defaultScale(2)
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
    public PercentageDiscountOutput calculate(PercentageDiscountInput input) {
        if (input == null || input.getOriginalPrice() == null || input.getRequestedDiscountPercent() == null) {
            throw new BusinessException("Dữ liệu đầu vào của công thức giảm giá không hợp lệ", HttpStatus.BAD_REQUEST);
        }
        BigDecimal price = input.getOriginalPrice();
        BigDecimal percent = input.getRequestedDiscountPercent();

        if (price.compareTo(BigDecimal.ZERO) < 0 || percent.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Giá gốc và tỷ lệ giảm giá không được là số âm", HttpStatus.BAD_REQUEST);
        }

        BigDecimal discount = price.multiply(percent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal finalPrice = price.subtract(discount);

        return PercentageDiscountOutput.builder()
                .originalPrice(price)
                .effectiveDiscountPercent(percent)
                .discountAmount(discount)
                .finalPrice(finalPrice)
                .build();
    }

    @Override
    public FormulaResult<PercentageDiscountOutput> execute(
            FormulaExecutionInput<PercentageDiscountInput> input,
            FormulaContext context) {

        if (input == null || input.getFacts() == null) {
            return FormulaResult.failure(KEY, "INVALID_FORMULA_INPUT", "Thiếu dữ liệu facts đầu vào");
        }

        PercentageDiscountInput facts = input.getFacts();
        BigDecimal price = facts.getOriginalPrice();
        BigDecimal requestedPercent = facts.getRequestedDiscountPercent();

        if (price == null || requestedPercent == null) {
            return FormulaResult.failure(KEY, "INVALID_NUMERIC_INPUT", "originalPrice và requestedDiscountPercent không được null");
        }

        if (price.compareTo(BigDecimal.ZERO) < 0 || requestedPercent.compareTo(BigDecimal.ZERO) < 0) {
            return FormulaResult.failure(KEY, "INVALID_NUMERIC_INPUT", "Giá gốc và phần trăm giảm không được mang giá trị âm");
        }

        FormulaContext ctx = context != null ? context : FormulaContext.defaultVnd();
        int scale = ctx.getScale();
        RoundingMode rm = ctx.getRoundingMode();

        // 1. Áp dụng ràng buộc tĩnh từ PolicyVersionParameter: maxPercent
        BigDecimal maxPercent = input.getDecimalParam("maxPercent");
        BigDecimal effectivePercent = requestedPercent;
        boolean capApplied = false;

        if (maxPercent != null && requestedPercent.compareTo(maxPercent) > 0) {
            effectivePercent = maxPercent;
            capApplied = true;
        }

        // 2. Tính số tiền giảm giá
        BigDecimal discountAmount = price.multiply(effectivePercent)
                .divide(BigDecimal.valueOf(100), scale, rm);

        // 3. Tính giá cuối cùng
        BigDecimal finalPrice = price.subtract(discountAmount);
        if (finalPrice.compareTo(BigDecimal.ZERO) < 0) {
            finalPrice = BigDecimal.ZERO;
        }

        PercentageDiscountOutput output = PercentageDiscountOutput.builder()
                .originalPrice(price)
                .effectiveDiscountPercent(effectivePercent)
                .discountAmount(discountAmount)
                .finalPrice(finalPrice)
                .build();

        Map<String, Object> diagnostics = new LinkedHashMap<>();
        diagnostics.put("formulaKey", KEY.toString());
        diagnostics.put("originalPrice", price);
        diagnostics.put("requestedPercent", requestedPercent);
        diagnostics.put("effectivePercent", effectivePercent);
        diagnostics.put("policyCapMaxPercent", maxPercent);
        diagnostics.put("capApplied", capApplied);
        diagnostics.put("scale", scale);
        diagnostics.put("roundingMode", rm.name());
        diagnostics.put("currency", ctx.getCurrency());

        return FormulaResult.success(KEY, output, diagnostics);
    }
}
