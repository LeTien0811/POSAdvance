package com.posadvance.platform.order.internal.service.discount;

import lombok.Getter;

/**
 * Thrown when order discount allocation fails due to domain rule violations:
 * - Negative discount (DISCOUNT_MUST_BE_NON_NEGATIVE)
 * - Discount exceeding total eligible amount without explicit capping policy (DISCOUNT_EXCEEDS_ELIGIBLE_AMOUNT)
 */
@Getter
public class DiscountAllocationException extends RuntimeException {

    private final String errorCode;

    public DiscountAllocationException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public DiscountAllocationException(String errorCode) {
        super("Discount allocation failed with error code: " + errorCode);
        this.errorCode = errorCode;
    }
}

