package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.MerchantCategoryDto;

import java.util.List;

public interface MerchantCategoryAssignmentQueryApi {

    List<MerchantCategoryDto> getByCategoryIds(List<String> categoryIds);

    List<MerchantCategoryDto> getByCategoryId(String categoryId);

    List<MerchantCategoryDto> getByMerchant(String merchantId);

    List<MerchantCategoryDto> getByMerchantIds(List<String> merchantIds);
}
