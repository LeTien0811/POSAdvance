package com.posadvance.platform.order.internal.salesreturn.dto.request;

import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DisburseRefundRequest {

    private BigDecimal amount;

    @Builder.Default
    private String paymentMethod = "CASH";

    private String notes;
}
