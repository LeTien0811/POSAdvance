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
 * Công thức tính giảm giá theo phần trăm V2 (PM-08 Version Management & Replay).
 * Nâng cấp thuật toán:
 * - Khi tính theo VND, số tiền giảm giá được làm tròn đến hàng đơn vị 1,000 VND (phù hợp thanh toán tiền mặt tại quầy).
 * - Phiên bản V1 được giữ nguyên tuyệt đối để bảo đảm replay các Order cũ hoàn toàn chính xác.
 */
@Component
@Slf4j
public class PercentageDiscountFormulaV2 implements TypedFormula<PercentageDiscountInput, PercentageDiscountOutput> {

    public static final String CODE = "PERCENTAGE_DISCOUNT";
    public static final int VERSION = 2;

    private static final FormulaKey KEY = new FormulaKey(CODE, VERSION);

    private static final FormulaDefinition DEFINITION = FormulaDefinition.builder()
            .key(KEY)
            .name("Công thức giảm giá theo phần trăm V2 (Làm tròn chuẩn bán lẻ 1,000 VND)")
            .description("Mở rộng từ V1, tự động làm tròn số tiền giảm giá về bội số 1,000 VND khi thanh toán tiền mặt VND")
            .supportedRuleTypes(Set.of("PROMOTION_MAX_DISCOUNT_PERCENT"))
            .compatibleParameterSchemaVersions(Set.of(1))
            .requiredRuntimeFacts(Set.of("originalPrice", "requestedDiscountPercent"))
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
    public PercentageDiscountOutput calculate(PercentageDiscountInput input) {
        if (input == null || input.getOriginalPrice() == null || input.getRequestedDiscountPercent() == null) {
            throw new BusinessException("Dữ liệu đầu vào của công thức giảm giá không hợp lệ", HttpStatus.BAD_REQUEST);
        }
        BigDecimal price = input.getOriginalPrice();
        BigDecimal percent = input.getRequestedDiscountPercent();

        BigDecimal rawDiscount = price.multiply(percent).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
        // Làm tròn tới bội số 1,000
        BigDecimal roundedDiscount = roundToThousand(rawDiscount);
        BigDecimal finalPrice = price.subtract(roundedDiscount);

        return PercentageDiscountOutput.builder()
                .originalPrice(price)
                .effectiveDiscountPercent(percent)
                .discountAmount(roundedDiscount)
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

        // 1. Áp dụng trần maxPercent
        BigDecimal maxPercent = input.getDecimalParam("maxPercent");
        BigDecimal effectivePercent = requestedPercent;
        boolean capApplied = false;

        if (maxPercent != null && requestedPercent.compareTo(maxPercent) > 0) {
            effectivePercent = maxPercent;
            capApplied = true;
        }

        // 2. Tính tiền giảm thô
        BigDecimal rawDiscount = price.multiply(effectivePercent)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

        // 3. Nếu tiền tệ là VND thì làm tròn tới 1,000
        BigDecimal discountAmount;
        if ("VND".equalsIgnoreCase(ctx.getCurrency())) {
            discountAmount = roundToThousand(rawDiscount);
        } else {
            discountAmount = rawDiscount.setScale(ctx.getScale(), ctx.getRoundingMode());
        }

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
        diagnostics.put("versionNotes", "V2 retail 1,000 VND rounding");
        diagnostics.put("originalPrice", price);
        diagnostics.put("requestedPercent", requestedPercent);
        diagnostics.put("effectivePercent", effectivePercent);
        diagnostics.put("capApplied", capApplied);
        diagnostics.put("rawDiscount", rawDiscount);
        diagnostics.put("roundedDiscount", discountAmount);
        diagnostics.put("currency", ctx.getCurrency());

        return FormulaResult.success(KEY, output, diagnostics);
    }

    private static BigDecimal roundToThousand(BigDecimal amount) {
        if (amount == null) return BigDecimal.ZERO;
        BigDecimal thousand = new BigDecimal("1000");
        return amount.divide(thousand, 0, RoundingMode.HALF_UP).multiply(thousand);
    }
}
