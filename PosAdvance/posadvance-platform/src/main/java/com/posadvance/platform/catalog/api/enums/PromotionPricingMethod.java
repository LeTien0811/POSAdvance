package com.posadvance.platform.catalog.api.enums;

/** Pricing methods evidenced by PromotionItem, PromotionMath and PRO specs. */
public enum PromotionPricingMethod {
    FIXED_PRICE,
    PERCENT_OFF,
    AMOUNT_OFF,
    /** Mua X tặng Y: minQuantity = X, value = Y (số lượng tặng mỗi nhóm). */
    BUY_X_GET_Y
}
