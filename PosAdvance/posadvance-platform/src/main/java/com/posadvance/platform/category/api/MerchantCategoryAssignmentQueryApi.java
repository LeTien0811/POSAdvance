package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.MerchantCategoryDto;

import java.util.List;

public interface MerchantCategoryAssignmentQueryApi {

    List<MerchantCategoryDto> getByCategoryIds(List<String> categoryIds);

    List<MerchantCategoryDto> getByCategoryId(String categoryId);

    List<MerchantCategoryDto> getByMerchant(String merchantId);

    /** Bản kèm header WorkingContext của tab; thiếu header mặc định cấp gốc. */
    default List<MerchantCategoryDto> getByMerchant(String merchantId,
                                                    String contextType, String contextId) {
        return getByMerchant(merchantId);
    }

    List<MerchantCategoryDto> getByMerchantIds(List<String> merchantIds);
}
