package com.posadvance.platform.order.api.dto.calculation;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Line item request for Order checkout calculation.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CheckoutLineItemRequest {

    /**
     * Unique line identifier in client checkout session.
     */
    private String lineId;

    /**
     * Standardized Merchant Product ID in Catalog.
     */
    @NotBlank(message = "Mã sản phẩm Merchant (merchantProductId) không được để trống")
    private String merchantProductId;

    /**
     * Purchased quantity (must be strictly positive).
     */
    @NotNull(message = "Số lượng mua không được để trống")
    @DecimalMin(value = "0.0001", message = "Số lượng mua phải lớn hơn 0")
    private BigDecimal quantity;

    /**
     * Whether this line is eligible for proportional whole-order discount allocation.
     * Defaults to true if not specified.
     */
    @Builder.Default
    private Boolean discountEligible = true;

    /**
     * Explicit tax-inclusive flag override (true = price includes VAT, false = price excludes VAT).
     * If null, tax resolver determines default behavior based on legal tax rule.
     */
    private Boolean isTaxInclusive;
}

