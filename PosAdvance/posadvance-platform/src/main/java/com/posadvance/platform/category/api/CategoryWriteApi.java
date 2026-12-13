package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;

public interface CategoryWriteApi {

    void useInitialCategory(String categoryId);

    CategoryResponse createCategory(ManagerCategoryMerchantRequest request);

    CategoryResponse updateCategory(ManagerCategoryMerchantRequest request, String categoryId);

    void inActiveCategory(String categoryId);

    void activeCategory(String categoryId);
}
