package com.posadvance.platform.category.api.dto;

public record SystemCategoryResponse(
        String categoryId,
        String code,
        String activityCode,
        String name,
        String description,
        String status,
        Integer sortOrder,
        boolean initialCategory,
        Long version) {

}
