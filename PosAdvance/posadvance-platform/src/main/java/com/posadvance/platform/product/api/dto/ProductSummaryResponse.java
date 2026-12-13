package com.posadvance.platform.product.api.dto;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductSummaryResponse {
    private String productId;
    private String merchantId;
    private String categoryId;
    private String name;
    private String description;
    private String sku;
    private String barcode;
    private String unitCode;
    private Boolean trackInventory;
    private String status;

    private String categoryName;
    private String activityCode;

    private String price;

    private String createdBy;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
