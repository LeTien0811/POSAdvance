package com.posadvance.platform.category.api.dto;

public record ManagerCategoryMerchantRequest(
                String code,

                String activityCode,

                String name,

                String status,

                String description,

                Integer sortOrder) {

}
