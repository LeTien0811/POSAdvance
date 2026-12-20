package com.posadvance.platform.order.internal.salesreturn.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnCaseItemResponse {

    private UUID id;
    private UUID orderItemId;
    private String merchantProductId;
    private String lotId;
    private BigDecimal requestedQty;
    private BigDecimal receivedQty;
    private BigDecimal unitPrice;
    private BigDecimal unitCost;
    private String soldUnitCode;
    private BigDecimal conversionRate;
    private String baseUnitCode;
    private BigDecimal requestedBaseQty;
    private BigDecimal receivedBaseQty;
    private String costEvidenceStatus;
    private java.util.List<LotAllocation> lotAllocations;

    public record LotAllocation(String lotId, BigDecimal baseQuantity, BigDecimal unitCost) {
    }
    private BigDecimal lineTotal;
    private String disposition;
    private String dispositionStatus;
    private String restockPolicyVersion;

    private String dispositionConfirmedBy;
    private java.time.LocalDateTime dispositionConfirmedAt;
    private String dispositionNotes;
    private ReturnInspectionResponse inspection;
}
