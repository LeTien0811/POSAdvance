package com.posadvance.platform.category.api;

import java.util.List;

import com.posadvance.platform.category.api.dto.ProductCategoryDto;

public interface ProductCategoryAssignmentQueryApi {
    List<ProductCategoryDto> getByCategoryId(String categoryId);

    List<ProductCategoryDto> getByCategoryIds(List<String> categoryIds);

    List<ProductCategoryDto> getByProductId(String productId);

    List<ProductCategoryDto> getByProductIds(List<String> productIds);

    boolean existsByProductId(String productId);
}
