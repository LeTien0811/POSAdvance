package com.posadvance.platform.accounting.api.tax;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

/** No caller-provided rates, exemptions, taxpayer method or net-of-tax subtraction. */
public record HouseholdTurnoverLineRequest(@NotBlank @Size(max=64) String activityCode,
        @NotNull @DecimalMin("0") @Digits(integer=15,fraction=4) BigDecimal grossTurnover) { }
