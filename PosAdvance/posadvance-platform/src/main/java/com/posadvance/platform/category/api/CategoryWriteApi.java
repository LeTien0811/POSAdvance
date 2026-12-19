package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.CategoryCopyCustomizeRequest;
import com.posadvance.platform.category.api.dto.CategoryReplacementPreview;
import com.posadvance.platform.category.api.dto.CategoryReplacementRequest;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.CategoryStatusRequest;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;

/**
 * Ghi Category phía Customer (Commit 4/7, 2c Category đợt 1, mục
 * 4.2-4.4): chỉ ngữ cảnh MERCHANT được ghi; GROUP/STORE chỉ đọc và bị
 * 403 kèm lý do tiếng Việt. Category SYSTEM không sửa/ngưng ở đường
 * này (403), Category riêng của Merchant khác trả 404
 * anti-enumeration. Mọi mutation ghi category_change_audit cùng
 * transaction; expectedVersion bắt buộc trên update/status/replace.
 *
 * <p>Mô hình adopt đã dứt điểm: không còn use-initial và không còn
 * ghi merchant-assignments công khai; Merchant dùng trực tiếp Category
 * SYSTEM ACTIVE hoặc copy-on-customize thành bản riêng.</p>
 */
public interface CategoryWriteApi {

    // Mọi method ghi có bản kèm header WorkingContext của tab
    // (X-Context-Type/Id): cấp đang chọn đã xác thực quyết định quyền
    // ghi, không phải cấp thành viên gốc (GROUP_OWNER xuống Chuỗi
    // vẫn mang membershipScope GROUP nhưng ghi được ở cấp Chuỗi;
    // ở Hệ Thống/Điểm thì 403 chỉ đọc). Thiếu header mặc định cấp gốc.

    CategoryResponse createCategory(ManagerCategoryMerchantRequest request);

    default CategoryResponse createCategory(ManagerCategoryMerchantRequest request,
                                            String contextType, String contextId) {
        return createCategory(request);
    }

    CategoryResponse updateCategory(ManagerCategoryMerchantRequest request, String categoryId);

    default CategoryResponse updateCategory(ManagerCategoryMerchantRequest request, String categoryId,
                                            String contextType, String contextId) {
        return updateCategory(request, categoryId);
    }

    /** Kích hoạt/ngưng Category riêng; reason tùy chọn tối đa 500. */
    CategoryResponse changeStatus(String categoryId, CategoryStatusRequest request);

    default CategoryResponse changeStatus(String categoryId, CategoryStatusRequest request,
                                          String contextType, String contextId) {
        return changeStatus(categoryId, request);
    }

    CategoryResponse inActiveCategory(String categoryId, CategoryStatusRequest request);

    default CategoryResponse inActiveCategory(String categoryId, CategoryStatusRequest request,
                                              String contextType, String contextId) {
        return inActiveCategory(categoryId, request);
    }

    CategoryResponse activeCategory(String categoryId, CategoryStatusRequest request);

    default CategoryResponse activeCategory(String categoryId, CategoryStatusRequest request,
                                            String contextType, String contextId) {
        return activeCategory(categoryId, request);
    }

    /**
     * Phương án C: sao chép Category SYSTEM ACTIVE thành bản riêng của
     * Merchant, chỉ chuyển productIds được chọn (khử trùng; rỗng được
     * phép; lẫn Product ngoài Merchant rollback toàn bộ). Response kèm
     * movedProductCount.
     */
    CategoryResponse copyCustomize(String categoryId, CategoryCopyCustomizeRequest request);

    default CategoryResponse copyCustomize(String categoryId, CategoryCopyCustomizeRequest request,
                                           String contextType, String contextId) {
        return copyCustomize(categoryId, request);
    }

    /** Đếm sản phẩm sẽ bị chuyển khi thay thế, không thay đổi dữ liệu. */
    CategoryReplacementPreview previewReplacement(String categoryId);

    default CategoryReplacementPreview previewReplacement(String categoryId,
                                                          String contextType, String contextId) {
        return previewReplacement(categoryId);
    }

    /**
     * Chuyển toàn bộ Product của Merchant (ACTIVE + INACTIVE) sang
     * danh mục thay thế (SYSTEM ACTIVE không adopt hoặc riêng của mình)
     * rồi ngưng danh mục nguồn; trả số sản phẩm đã chuyển. Khóa
     * Category theo categoryId tăng dần, kiểm tra expectedVersion, rồi
     * Product tăng dần trong contract Product, đếm lại trước INACTIVE.
     */
    int replaceAndInactivate(String categoryId, CategoryReplacementRequest request);

    default int replaceAndInactivate(String categoryId, CategoryReplacementRequest request,
                                     String contextType, String contextId) {
        return replaceAndInactivate(categoryId, request);
    }

    /**
     * Khóa hàng danh mục FOR SHARE (PESSIMISTIC_READ, Commit 2a đổi từ
     * FOR UPDATE) trong transaction hiện tại và kiểm tra danh mục thuộc
     * Merchant (hoặc SYSTEM dùng trực tiếp) và đang ACTIVE. Module gán
     * sản phẩm gọi trước khi khóa/ghi Product và assignment (thứ tự
     * Category -&gt; Product chống AB-BA); khóa giữ tới khi transaction
     * kết thúc nên tắt/thay thế danh mục (FOR UPDATE) không chen giữa,
     * nhưng nhiều request cùng gắn Category SYSTEM không xếp hàng.
     * Contract đầy đủ gồm requireSystemOnly ở
     * CategoryQueryApi.lockAndValidateSelectableCategory.
     */
    void lockActiveCategory(String merchantId, String categoryId);
}
