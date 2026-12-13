package com.posadvance.platform.category.api.dto;

import java.time.LocalDateTime;

import com.posadvance.platform.category.api.enums.ScopeEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CategoryResponse {
    private String categoryId;
    private String code;
    private ScopeEnum scope;
    private String merchantId;
    private String activityCode;
    private String name;
    private String description;
    private String status;
    private Integer sortOrder;
    private Long version;
    private long productCount;
    private String createdByMembershipId;
    private String updatedByMembershipId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public CategoryResponse(
            String categoryId,
            String merchantId,
            String name,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            Long productCount) {

        this.categoryId = categoryId;
        this.merchantId = merchantId;
        this.name = name;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.productCount = productCount;
    }
}
