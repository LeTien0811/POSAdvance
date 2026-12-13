package com.posadvance.platform.order.api.dto.calculation;

import com.posadvance.platform.order.internal.enums.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for atomically persisting a calculated Order into the database.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderCheckoutCommitRequest {

    /**
     * Inner calculation request containing lines and pricing/tax configuration.
     */
    @NotNull(message = "Thông tin tính toán checkout không được để trống")
    @Valid
    private OrderCheckoutCalculationRequest calculationRequest;

    /**
     * Client idempotency key for network resilience and deduplication.
     */
    private String idempotencyKey;

    /**
     * Intended payment method for the order (e.g. CASH, BANK_TRANSFER).
     */
    @Builder.Default
    private PaymentMethod paymentMethod = PaymentMethod.CASH;

    /**
     * Identity of actor initiating checkout commit.
     */
    @NotBlank(message = "Mã định danh nhân viên/thu ngân (actorId) không được để trống")
    private String actorId;

    /**
     * Role of actor initiating checkout commit (e.g. CASHIER, STORE_MANAGER).
     */
    @Builder.Default
    private String actorRole = "CASHIER";
}

