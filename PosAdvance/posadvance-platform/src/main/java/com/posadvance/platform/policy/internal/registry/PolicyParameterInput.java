package com.posadvance.platform.policy.internal.registry;

import java.math.BigDecimal;

/** One typed value; unit applies only to decimals. */
public record PolicyParameterInput(
                String key,
                BigDecimal decimalValue,
                Boolean booleanValue,
                String textValue,
                String unit) {
}
