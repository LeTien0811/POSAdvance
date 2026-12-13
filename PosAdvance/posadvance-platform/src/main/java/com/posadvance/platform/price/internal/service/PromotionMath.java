package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Shared unit-price calculation. Invalid persisted rules must fail, not silently change prices. */
public final class PromotionMath {
    private PromotionMath() {}

    public static void validate(PromotionPricingMethod method, BigDecimal value, BigDecimal minimum) {
        if (method == null || value == null || value.signum() < 0
                || (minimum != null && minimum.signum() <= 0)
                || (method == PromotionPricingMethod.PERCENT_OFF && value.compareTo(BigDecimal.valueOf(100)) > 0)) {
            throw new IllegalArgumentException("PROMOTION_INVALID_RULE");
        }
    }

    public static BigDecimal apply(BigDecimal base, BigDecimal quantity, PromotionPricingMethod method,
                                   BigDecimal value, BigDecimal minimum) {
        validate(method, value, minimum);
        if (base == null || base.signum() < 0 || quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("PRICE_INVALID_INPUT");
        }
        if (minimum != null && quantity.compareTo(minimum) < 0) return base;
        return switch (method) {
            case FIXED_PRICE -> base.min(value);
            case AMOUNT_OFF -> base.subtract(value).max(BigDecimal.ZERO);
            case PERCENT_OFF -> base.subtract(base.multiply(value).divide(BigDecimal.valueOf(100), 2,
                    RoundingMode.HALF_UP)).max(BigDecimal.ZERO);
            case BUY_X_GET_Y -> buyXGetY(base, quantity, value, minimum);
        };
    }

    /**
     * Mua X (minimum) tặng Y (value) mỗi nhóm đủ X+Y: giá đơn vị bình quân
     * = base x (số lượng tính tiền / tổng số lượng), làm tròn HALF_UP 2 chữ số.
     * Y phải là số nguyên dương; X mặc định 1 khi không khai báo.
     */
    private static BigDecimal buyXGetY(BigDecimal base, BigDecimal quantity,
                                       BigDecimal giftQuantity, BigDecimal buyQuantity) {
        BigDecimal buy = buyQuantity == null ? BigDecimal.ONE : buyQuantity;
        if (giftQuantity.signum() <= 0
                || giftQuantity.stripTrailingZeros().scale() > 0
                || buy.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("PROMOTION_INVALID_RULE");
        }
        BigDecimal groupSize = buy.add(giftQuantity);
        BigDecimal groups = quantity.divideToIntegralValue(groupSize);
        BigDecimal freeUnits = groups.multiply(giftQuantity);
        BigDecimal payableUnits = quantity.subtract(freeUnits);
        return base.multiply(payableUnits).divide(quantity, 2, RoundingMode.HALF_UP);
    }
}
