package com.posadvance.platform.order.internal.salesreturn.dto.request;

import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApproveRefundRequest {

    private BigDecimal approvedRefundAmount;

    private String notes;
}
