package com.posadvance.platform.inventory.internal.stock.dto.response;

import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.enums.StockIssueType;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockIssueResponse {

    private String id;
    private String merchantId;
    private String storeId;
    private String voucherNo;
    private StockIssueType issueType;
    private StockDocumentStatus status;
    private String notes;
    private String createdByMembershipId;
    private String postedByMembershipId;
    private LocalDateTime postedAt;
    private LocalDateTime createdAt;
    private List<StockIssueItemResponse> items;
}
