package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.MerchantCategoryDto;

public interface MerchantCategoryAssignmentWriteApi {

    MerchantCategoryDto createMerchantAssignment(String merchantId, String categoryId);

    MerchantCategoryDto updateMerchantAssignment(MerchantCategoryDto request);
}
