package com.posadvance.platform.order.api.dto.calculation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Top-level request for order checkout financial calculation.
 * Encapsulates store, customer, order-level discount, and item lines.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderCheckoutCalculationRequest {

    /**
     * Authenticated Tenant Merchant ID.
     */
    @NotBlank(message = "Mã Merchant không được để trống")
    private String merchantId;

    /**
     * Store / Branch ID where sale is occurring.
     */
    @NotBlank(message = "Mã Store không được để trống")
    private String storeId;

    /**
     * Optional customer ID for loyalty and profiling.
     */
    private String customerId;

    /**
     * Whole-order discount amount in VND.
     */
    @DecimalMin(value = "0.00", message = "Chiết khấu toàn đơn không được là số âm")
    @Builder.Default
    private BigDecimal orderLevelDiscount = BigDecimal.ZERO;

    /**
     * Statutory tax policy version (defaults to VN-VAT-2026.1).
     */
    @Builder.Default
    private String policyVersion = "VN-VAT-2026.1";

    /**
     * Purchased order items (minimum 1 item).
     */
    @NotEmpty(message = "Đơn hàng phải chứa ít nhất một sản phẩm")
    @Valid
    private List<CheckoutLineItemRequest> items;
}

