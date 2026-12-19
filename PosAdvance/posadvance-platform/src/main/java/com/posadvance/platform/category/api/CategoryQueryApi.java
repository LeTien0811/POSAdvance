package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.product.api.spi.CategoryLookupSpi;


import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface CategoryQueryApi  {

    /**
     * Danh sách Customer theo ma trận WorkingContext (Commit 4/7, 2c,
     * mục 4.2/4.3): GROUP chỉ đọc (lọc Merchant con thuộc Group qua
     * {@code merchantId}, tab SYSTEM chưa chọn Merchant con thì
     * productCount null, tab MERCHANT chưa chọn bị 400), MERCHANT thấy
     * SYSTEM ACTIVE + riêng của mình, STORE chỉ đọc SYSTEM ACTIVE +
     * riêng ACTIVE của Merchant chủ quản. {@code source} là
     * SYSTEM|MERCHANT hoặc null (cả hai theo ma trận); lọc context
     * trước phân trang, tìm kiếm literal locate(). Ngoài GROUP,
     * {@code merchantId} client gửi bị bỏ qua (không tin tenant client
     * khai).
     */
    Page<CategoryResponse> search(String keyword, String status, String source,
                                  String merchantId, Pageable pageable);

    /**
     * Bản có header WorkingContext của tab (X-Context-Type/Id): cấp
     * đang chọn đã xác thực quyết định ma trận, không phải cấp thành
     * viên gốc của actor (GROUP_OWNER xuống Chuỗi/Điểm vẫn mang
     * membershipScope GROUP). Thiếu header thì mặc định cấp gốc.
     */
    default Page<CategoryResponse> search(String keyword, String status, String source,
                                          String merchantId, Pageable pageable,
                                          String contextType, String contextId) {
        return search(keyword, status, source, merchantId, pageable);
    }

    /** Tương thích caller cũ: danh sách không lọc status/nguồn. */
    Page<CategoryResponse> searchForMerchant(String keyWork, Pageable pageAble);

    // Danh sách/CRUD Category SYSTEM ở SystemCategoryApi (Commit 3/7, 2b).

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
     * Ban theo merchantId da duoc caller xac minh tu WorkingContext
     * (Dot 3B Commit 2c): GROUP xuong Chuoi/He Thong loc Chuoi con thi
     * actor.merchantId goc co the null/khac Chuoi dang xem. Scope
     * SYSTEM + rieng cua dung merchantId, guard rong Map.of().
     */
    Map<String, CategorySummaryView> findSummariesByIdsForMerchant(
            String merchantId, Collection<String> categoryIds);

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

    /**
     * Tom tat Category SYSTEM theo lo cho System Portal (Dot 3B Commit
     * 2b): chi initialCategory=true, Category rieng cua Merchant bi
     * loai khoi ket qua (khong lo ton tai), guard rong tra Map.of().
     * Actor SYSTEM do caller (System Product) chot fail-closed truoc.
     */
    Map<String, CategorySummaryView> findSystemSummariesByIds(
            Collection<String> categoryIds);

    /**
     * Khoa FOR SHARE Category SYSTEM va xac minh ACTIVE truoc khi gan
     * cho mau san pham SYSTEM (Dot 3B Commit 2b). Khac ban Merchant:
     * khong can merchantId; Category rieng cua Merchant tra 404
     * anti-enumeration nhu khong ton tai. Caller goi trong transaction
     * ghi cua minh, truoc UOM/VAT/Media/Product theo thu tu khoa
     * toan cuc Category -> UOM -> VAT -> MediaAsset -> Product.
     */
    void lockAndValidateSystemCategory(String categoryId);

    String getCategoryName(String categoryId);

    void validateCategoryAccess(String categoryId, String merchantId);

    boolean existsById(String categoryId);

    /** Chi tiết theo ma trận WorkingContext; Merchant khác trả 404. */
    CategoryResponse detail(String categoryId);

    /**
     * Chi tiết kèm lọc Merchant con khi GROUP (productCount theo đúng
     * Merchant con đã validate thuộc Group; chưa chọn thì Category
     * SYSTEM có productCount null).
     */
    CategoryResponse detail(String categoryId, String merchantId);

    /**
     * Bản có header WorkingContext của tab (X-Context-Type/Id): cấp
     * đang chọn đã xác thực quyết định ma trận, không phải cấp thành
     * viên gốc của actor (GROUP_OWNER xuống Chuỗi/Điểm vẫn mang
     * membershipScope GROUP). Thiếu header thì mặc định cấp gốc.
     */
    default CategoryResponse detail(String categoryId, String merchantId,
                                    String contextType, String contextId) {
        return detail(categoryId, merchantId);
    }
}
