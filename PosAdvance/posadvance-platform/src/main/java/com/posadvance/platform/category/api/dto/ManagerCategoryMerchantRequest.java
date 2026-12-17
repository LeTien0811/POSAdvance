package com.posadvance.platform.category.api.dto;

public record ManagerCategoryMerchantRequest(
                String code,
                String activityCode,
                String name,
                String status,
                String description,
                Integer sortOrder,
                Long expectedVersion) {

        // Tương thích caller cũ (tạo mới không cần expectedVersion).
        public ManagerCategoryMerchantRequest(String code, String activityCode, String name,
                        String status, String description, Integer sortOrder) {
                this(code, activityCode, name, status, description, sortOrder, null);
        }
}
