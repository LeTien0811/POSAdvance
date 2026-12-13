package com.posadvance.platform.inventory.internal.stock.dto.response;

import com.posadvance.platform.inventory.internal.stock.enums.StockTransferStatus;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTransferResponse {

    private String id;
    private String merchantId;
    private String fromStoreId;
    private String toStoreId;
    private String transferNo;
    private StockTransferStatus status;
    private String notes;
    private String createdByMembershipId;
    private String dispatchedByMembershipId;
    private String receivedByMembershipId;
    private LocalDateTime dispatchedAt;
    private LocalDateTime receivedAt;
    private LocalDateTime createdAt;
    private List<StockTransferItemResponse> items;
}
