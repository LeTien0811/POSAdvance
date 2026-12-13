package com.posadvance.platform.inventory.internal.stock.dto.response;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StoreLotPriorityResponse {
    private String priorityId;
    private String merchantId;
    private String storeId;
    private String merchantProductId;
    private String lotId;
    private Integer priorityRank;
    private Boolean isActive;
    private String reason;
    private String createdBy;
    private LocalDateTime createdAt;
    private Long version;
}
