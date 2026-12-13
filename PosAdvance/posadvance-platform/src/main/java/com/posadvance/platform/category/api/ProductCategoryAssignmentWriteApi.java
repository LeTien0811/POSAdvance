package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.ProductCategoryDto;

public interface ProductCategoryAssignmentWriteApi {
    ProductCategoryDto createProductAssignmnent(String productId, String categoryId);

    ProductCategoryDto updateProductAssignmnent(ProductCategoryDto request);
}
