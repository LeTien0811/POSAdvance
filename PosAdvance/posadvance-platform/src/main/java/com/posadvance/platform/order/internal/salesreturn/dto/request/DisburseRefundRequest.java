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

    /** MANUAL_BANK_TRANSFER: quỹ BANK/E_WALLET chi hoàn và mã giao dịch
     *  ngân hàng bên ngoài làm bằng chứng (không gọi API provider). */
    private java.util.UUID moneyAccountId;

    private String externalReference;
}
