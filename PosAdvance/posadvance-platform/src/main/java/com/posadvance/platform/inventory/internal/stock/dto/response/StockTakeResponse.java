package com.posadvance.platform.inventory.internal.stock.dto.response;

import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTakeResponse {

    private String id;
    private String merchantId;
    private String storeId;
    private String adjustmentNo;
    private StockDocumentStatus status;
    private String notes;
    private String createdByMembershipId;
    private String approvedByMembershipId;
    private LocalDateTime approvedAt;
    private String postedByMembershipId;
    private LocalDateTime postedAt;
    private LocalDateTime createdAt;
    private List<StockTakeItemResponse> items;
}
