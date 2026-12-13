package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.SystemCategoryResponse;
import com.posadvance.platform.product.api.spi.CategoryLookupSpi;


import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface CategoryQueryApi  {

    // Tim tat ca cac category bao gom Hẹ Thong Va Cho Merchant -> Chi trong merchant
    Page<CategoryResponse> searchForMerchant(String keyWork, Pageable pageAble);
    
    // chi tim category he thong
    Page<SystemCategoryResponse> searchForSystem(String keyWork, Pageable pageAble);

    List<String>  findCategoryIdsByActivityCode(String activityCode);

    Map<String, String> getCategoryNames(Collection<String> categoryIds);

    /**
     * Tóm tắt Category theo danh sách id trong phạm vi Merchant của actor đã
     * xác minh (contract CategoryLookupSpi, CAT-10). Chỉ trả Category hệ
     * thống dùng chung hoặc Category thuộc đúng Merchant đó; Category của
     * Merchant khác bị loại khỏi kết quả, không lộ metadata xuyên tenant.
     * Thiếu actor thuộc Merchant thì fail-closed.
     */
    Map<String, CategoryLookupSpi.CategorySummary> getCategorySummaries(
            Collection<String> categoryIds);

    String getCategoryName(String categoryId);

    void validateCategoryAccess(String categoryId, String merchantId);

    boolean existsById(String categoryId);
    // xem chi tiet category
    CategoryResponse detail(String categoryId);
}
