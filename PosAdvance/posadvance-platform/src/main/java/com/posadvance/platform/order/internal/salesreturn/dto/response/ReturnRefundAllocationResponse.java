package com.posadvance.platform.order.internal.salesreturn.dto.response;

import com.posadvance.platform.order.internal.salesreturn.entity.ReturnRefundAllocation;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnRefundAllocationResponse {
    private UUID id;
    private UUID orderPaymentAllocationId;
    private Integer sequenceNo;
    private String originalMethod;
    private String refundMethod;
    private BigDecimal amount;
    private String status;
    private UUID moneyAccountId;
    private String externalReference;
    private UUID refundTransactionId;
    private UUID shiftId;
    private String switchReason;
    private String switchEvidenceReference;
    private String settledBy;
    private LocalDateTime settledAt;

    public static ReturnRefundAllocationResponse from(ReturnRefundAllocation a) {
        return builder().id(a.getId())
                .orderPaymentAllocationId(a.getOrderPaymentAllocationId())
                .sequenceNo(a.getSequenceNo())
                .originalMethod(a.getOriginalMethod())
                .refundMethod(a.getRefundMethod())
                .amount(a.getAmount())
                .status(a.getStatus())
                .moneyAccountId(a.getMoneyAccountId())
                .externalReference(a.getExternalReference())
                .refundTransactionId(a.getRefundTransactionId())
                .shiftId(a.getShiftId())
                .switchReason(a.getSwitchReason())
                .switchEvidenceReference(a.getSwitchEvidenceReference())
                .settledBy(a.getSettledBy())
                .settledAt(a.getSettledAt())
                .build();
    }
}
