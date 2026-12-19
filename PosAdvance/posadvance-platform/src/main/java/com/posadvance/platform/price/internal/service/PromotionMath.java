package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Tính giá khuyến mãi dùng chung. Quy tắc làm tròn (Đợt 5 Mục 10.2):
 * PERCENT_OFF giảm danh nghĩa = giá hiệu lực x value / 100, làm tròn
 * HALF_UP scale tiền tệ 2 như hành vi hiện hữu; trần pháp lý 50%
 * clamp riêng bằng RoundingMode.DOWN cùng scale 2 để tuyệt đối không
 * vượt 50% (xem {@link #legalCapDiscount}). AMOUNT_OFF/FIXED_PRICE
 * giữ độ chính xác giá trị cấu hình, chỉ chặn không âm/không vượt giá.
 * Dữ liệu luật không hợp lệ phải lỗi rõ, không âm thầm đổi giá.
 */
public final class PromotionMath {
    private PromotionMath() {}

    /** Scale tiền tệ hiện hữu của Pricing/Order (VND, line total scale 2). */
    public static final int MONEY_SCALE = 2;

    public static void validate(PromotionPricingMethod method, BigDecimal value, BigDecimal minimum) {
        if (method == null || value == null || value.signum() < 0
                || (minimum != null && minimum.signum() <= 0)
                || (method == PromotionPricingMethod.PERCENT_OFF && value.compareTo(BigDecimal.valueOf(100)) > 0)) {
            throw new IllegalArgumentException("PROMOTION_INVALID_RULE");
        }
    }

    /**
     * Giảm danh nghĩa theo một đơn vị bán trước trần 50%: FIXED_PRICE
     * là chênh giá (caller bỏ qua khi giá cố định >= giá hiệu lực),
     * AMOUNT_OFF chặn trần bằng chính giá hiệu lực, PERCENT_OFF làm
     * tròn HALF_UP scale 2 khớp {@link #apply} hiện hữu. BUY_X_GET_Y
     * không thuộc engine Đợt 5 nên không tính ở đây.
     */
    public static BigDecimal nominalUnitDiscount(BigDecimal base, PromotionPricingMethod method,
                                                 BigDecimal value) {
        validate(method, value, null);
        if (base == null || base.signum() < 0) {
            throw new IllegalArgumentException("PRICE_INVALID_INPUT");
        }
        return switch (method) {
            case FIXED_PRICE -> base.subtract(value).max(BigDecimal.ZERO);
            case AMOUNT_OFF -> value.min(base);
            case PERCENT_OFF -> base.multiply(value)
                    .divide(BigDecimal.valueOf(100), MONEY_SCALE, RoundingMode.HALF_UP)
                    .min(base);
            case BUY_X_GET_Y -> throw new IllegalArgumentException("PROMOTION_INVALID_RULE");
        };
    }

    /** Trần giảm 50% giá hiệu lực, làm tròn DOWN scale tiền tệ. */
    public static BigDecimal legalCapDiscount(BigDecimal base) {
        if (base == null || base.signum() < 0) {
            throw new IllegalArgumentException("PRICE_INVALID_INPUT");
        }
        return base.multiply(new BigDecimal("0.5"))
                .setScale(MONEY_SCALE, RoundingMode.DOWN);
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
     * Giữ cho dữ liệu/đường đọc cũ; engine Đợt 5 không áp BUY_X_GET_Y.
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
