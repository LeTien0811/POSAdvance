package com.posadvance.platform.order.internal.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConfirmDirectPaymentRequest {

    @NotBlank(message = "paymentMethod không được để trống")
    private String paymentMethod;
    /** Quỹ nhận tiền (tùy chọn): trống thì backend chọn quỹ CASH/BANK duy nhất của Store. */
    private java.util.UUID moneyAccountId;
}
