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

    /**
     * 6A-5b: chi tiet quyet toan tung dong phan bo hoan (sequenceNo cua
     * return_refund_allocations). Trong = mac dinh dung kenh goc da lap ke
     * hoach khi duyet; field cu o tren chi con la duong tuong thich don mot
     * kenh/legacy.
     */
    private java.util.List<AllocationInstruction> allocations;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AllocationInstruction {
        private Integer sequenceNo;
        /** CASH hoac MANUAL_BANK_TRANSFER; trong = giu kenh da lap ke hoach. */
        private String refundMethod;
        private java.util.UUID moneyAccountId;
        private String externalReference;
        /** Bat buoc khi quan ly doi chuyen khoan goc sang tien mat. */
        private String switchReason;
        private String switchEvidenceReference;
    }
}
