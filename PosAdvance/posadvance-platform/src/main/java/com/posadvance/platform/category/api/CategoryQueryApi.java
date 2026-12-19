package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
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

    /**
     * Tóm tắt Category theo lô (Commit 2a): guard rỗng/null trả Map.of()
     * không bắn SQL IN (); một query projection duy nhất, scope theo
     * Merchant của actor đã xác minh (SYSTEM dùng chung hoặc riêng của
     * đúng Merchant, Category Merchant khác bị loại, fail-closed khi
     * thiếu actor). Cache-ready: key dự kiến
     * category:summaries:{merchantId}:{hashOfIds}, chưa bật cache đợt này.
     */
    Map<String, CategorySummaryView> findSummariesByIds(Collection<String> categoryIds);

    /**
     * Danh mục ACTIVE chọn được của một Merchant (SYSTEM + riêng của
     * đúng Merchant) cho thanh lọc POS/tạo-adopt Product/store-selling.
     * Một query, sắp (initialCategory DESC, sortOrder ASC, name ASC),
     * giới hạn an toàn ở implementation. Cache-ready: key dự kiến
     * category:list:{merchantId}:ACTIVE:CATALOG, evict theo merchantId
     * sau mutation Category của Merchant và evict SYSTEM sau mutation
     * System; chưa bật Redis/@Cacheable trong đợt này.
     */
    List<CategorySummaryView> findActiveCatalogCategoriesForMerchant(String merchantId);

    /**
     * Khóa FOR SHARE (PESSIMISTIC_READ) hàng Category trong transaction
     * hiện tại và kiểm tra chọn được: tồn tại, ACTIVE, đúng phạm vi
     * (SYSTEM dùng chung hoặc thuộc đúng Merchant qua owner_merchant_id;
     * requireSystemOnly=true thì bắt buộc SYSTEM). Thay
     * validateCategoryAccess không khóa ở đường tạo/sửa/adopt Product
     * và ProductTemplate (vá TOCTOU mà không xếp hàng FOR UPDATE trên
     * Category SYSTEM dùng chung). Thứ tự khóa bắt buộc Category -&gt;
     * Product: caller gọi method này TRƯỚC khi khóa/ghi dòng Product.
     * Category riêng của Merchant khác trả 404 không lộ tồn tại.
     */
    void lockAndValidateSelectableCategory(String merchantId, String categoryId,
                                           boolean requireSystemOnly);

    String getCategoryName(String categoryId);

    void validateCategoryAccess(String categoryId, String merchantId);

    boolean existsById(String categoryId);
    // xem chi tiet category
    CategoryResponse detail(String categoryId);
}
