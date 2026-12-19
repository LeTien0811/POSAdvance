package com.posadvance.platform.price.api.dto.response;

import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;


@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromotionResponse {
    private String id;
    private String merchantId;
    private String name;
    private String description;
    private PromotionScopeType scopeType;
    private LocalDateTime startsAt;
    private LocalDateTime endsAt;
    private PromotionStatus status;
    private List<String> storeIds;
    private List<PromotionItemResponse> items;
    private String createdByMembershipId;
    private String updatedByMembershipId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;

    @Builder.Default
    private PromotionConflictPolicy conflictPolicy = PromotionConflictPolicy.BEST_PRICE;

    @Builder.Default
    private Integer priority = 0;

    private String stackingGroup;
    private boolean concentratedProgram;
    private String legalReference;
}
