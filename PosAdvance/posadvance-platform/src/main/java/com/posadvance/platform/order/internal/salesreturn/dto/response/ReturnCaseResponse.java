package com.posadvance.platform.order.internal.salesreturn.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnCaseResponse {

    private UUID id;
    private String returnNo;
    private UUID orderId;
    private String merchantId;
    private String storeId;
    private String returnStatus;
    private String refundStatus;
    private boolean refundRequested;
    private BigDecimal requestedAmount;
    private BigDecimal approvedRefundAmount;
    private BigDecimal approvedDirectTurnoverVatAmount;
    private BigDecimal actualRefundedAmount;
    // BCR-03: phần đã giảm công nợ và phần còn phải chi tiền (approved - debtAdjusted).
    private BigDecimal debtAdjustedAmount;
    private BigDecimal remainingRefundAmount;
    private String requestedBy;
    private String clientRequestId;
    private String approvedBy;
    private String approvalNotes;
    private LocalDateTime rejectedAt;
    private String disbursedBy;
    private LocalDateTime disbursedAt;
    private UUID refundTransactionId;
    private UUID refundShiftId;
    private String disbursementBlockReason;
    // Hoàn tiền thủ công: FE xác nhận REFUNDED theo phương thức + mã giao dịch.
    private String refundMethod;
    private UUID refundMoneyAccountId;
    private String refundExternalReference;
    private String rejectedBy;
    private String rejectionReason;
    private String reason;
    private LocalDateTime requestedAt;
    private LocalDateTime approvedAt;
    private LocalDateTime completedAt;
    private List<ReturnRefundAllocationResponse> refundAllocations;
    private List<ReturnCaseItemResponse> items;
    private List<ReturnEvidenceResponse> evidences;
}
