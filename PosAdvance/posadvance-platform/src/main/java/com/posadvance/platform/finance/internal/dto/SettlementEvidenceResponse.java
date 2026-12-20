package com.posadvance.platform.finance.internal.dto;
import java.sql.Timestamp;
import java.util.UUID;

/** Payment/Order evidence only; bank settlement requires separate verified statement evidence. */
public record SettlementEvidenceResponse(UUID paymentId, String storeId, String orderId, String orderCode,
        String amount, String orderAmount, String difference, String paymentMethod, String paymentStatus,
        String orderStatus, Timestamp occurredAt, String matchStatus, String bankSettlementStatus,
        String evidenceNote, String comparisonBasis, String expectedPaymentAmount,
        String orderAllocationTotal, String allocatedDebtAmount) {}
