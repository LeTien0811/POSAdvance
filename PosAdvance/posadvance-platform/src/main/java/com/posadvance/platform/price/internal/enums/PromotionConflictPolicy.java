package com.posadvance.platform.price.internal.enums;

/** Overlapping campaigns must agree on policy. Lower numeric priority wins. */
public enum PromotionConflictPolicy {
    BEST_PRICE, PRIORITY, STACKING
}
