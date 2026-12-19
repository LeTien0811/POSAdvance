package com.posadvance.platform.product.api;

import java.util.Collection;
import java.util.Map;

/**
 * Contract liên module Product xuất cho Category (Commit 2a Category
 * đợt 1, mục 3.2 kế hoạch). Nguồn canonical duy nhất cho quan hệ
 * Product-Category là ProductCategoryAssignment
 * (category_schema.merchant_categories_assignment, dòng product_id);
 * logic mirror merchant_products.category_id đã bị xóa, không đọc/ghi
 * cột đó ở bất kỳ method nào dưới đây.
 *
 * <p>Module ngoài không truy cập trực tiếp schema Product/Category;
 * mọi đếm/chuyển đi qua contract này, merchantId luôn do caller lấy từ
 * WorkingContext đã xác thực. Chỉ trả số tổng hợp, không lộ tên
 * Merchant/Product xuyên tenant.</p>
 */
public interface ProductCategoryDependencyApi {

    /** Breakdown phụ thuộc chặn ngưng Category SYSTEM, chỉ số tổng hợp. */
    record CategoryDependencySummary(long activeProductCount, long publishedTemplateCount) {
        public long totalCount() {
            return activeProductCount + publishedTemplateCount;
        }
    }

    /** Số Product của một Merchant gắn một Category, tách trạng thái. */
    record MerchantCategoryProductCounts(long activeCount, long inactiveCount) {
        public long totalCount() {
            return activeCount + inactiveCount;
        }
    }

    /**
     * Đếm phụ thuộc ACTIVE/PUBLISHED của một Category trên toàn hệ thống
     * (cổng chặn ngưng SYSTEM, không cascade): (a) Product ACTIVE gắn
     * Category qua assignment canonical, cộng Product ACTIVE có
     * initial_product gắn Category đó, khử trùng theo productId;
     * (b) ProductTemplate PUBLISHED có category_id trỏ Category.
     * Product INACTIVE và Template chưa PUBLISHED không vào cổng này.
     * Gói trong contract này để đợt sau bỏ nhánh product_templates
     * không đổi chữ ký caller.
     */
    CategoryDependencySummary countActiveCategoryDependencies(String categoryId);

    /**
     * Breakdown đầy đủ phụ thuộc của một Category SYSTEM trên toàn hệ
     * thống cho preview thay thế (Phase 1): Product tách ACTIVE/không
     * ACTIVE (gắn trực tiếp hoặc qua initial_product, khử trùng theo
     * productId), ProductTemplate tách PUBLISHED/trạng thái khác.
     * Chỉ số tổng hợp, không lộ Chuỗi Kinh Doanh/sản phẩm nào.
     */
    record SystemCategoryDependencyPreview(
            long activeProductCount, long inactiveProductCount,
            long publishedTemplateCount, long otherTemplateCount) {
        public long totalCount() {
            return activeProductCount + inactiveProductCount
                    + publishedTemplateCount + otherTemplateCount;
        }
    }

    /** Kết quả chuyển phụ thuộc SYSTEM: số Product duy nhất + số template. */
    record SystemCategoryReassignment(int movedProductCount, int movedTemplateCount) {
    }

    SystemCategoryDependencyPreview previewSystemCategoryDependencies(String categoryId);

    /**
     * Chuyển toàn bộ phụ thuộc của Category SYSTEM nguồn sang Category
     * SYSTEM đích (caller đã khóa FOR UPDATE cả hai Category theo
     * categoryId tăng dần và xác minh đích ACTIVE): mọi dòng assignment
     * (Product ACTIVE + INACTIVE, gồm dòng của initial_product; dòng
     * trùng đích theo product_id/merchant_id bị xóa thay vì nhân đôi)
     * và mọi ProductTemplate (PUBLISHED + trạng thái khác, tránh mẫu
     * nháp trỏ vào danh mục đã ngưng). Khóa Product tăng dần, rồi dòng
     * assignment, rồi template, trong transaction của caller.
     */
    SystemCategoryReassignment reassignSystemCategoryDependencies(
            String fromCategoryId, String toCategoryId);

    /**
     * productCount hiển thị trên danh sách Category: một query GROUP BY,
     * chỉ Product ACTIVE của đúng Merchant, guard rỗng/null trả Map.of()
     * không bắn SQL IN (). Không đếm xuyên tenant.
     */
    Map<String, Long> countProductsByCategoryIdsForMerchant(
            String merchantId, Collection<String> categoryIds);

    /**
     * Đếm Product của Merchant gắn Category tách ACTIVE/INACTIVE cho
     * replacement-preview (điều kiện bắt chọn đích dựa totalCount).
     */
    MerchantCategoryProductCounts countMerchantProductsByCategory(
            String merchantId, String categoryId);

    /**
     * Phương án C: chỉ chuyển các productIds được chọn (bất kể trạng
     * thái) từ Category nguồn sang đích. Danh sách rỗng/null trả 0,
     * không chuyển sản phẩm nào. Khử trùng đầu vào; khóa Product theo
     * productId tăng dần; lẫn productId ngoài Merchant hoặc không gắn
     * Category nguồn thì rollback toàn bộ transaction của caller.
     * Caller phải đã khóa Category nguồn/đích trước (thứ tự khóa
     * Category -&gt; Product chống AB-BA).
     */
    int reassignSelectedProducts(String merchantId, String fromCategoryId,
                                 String toCategoryId, Collection<String> selectedProductIds);

    /**
     * replace-and-inactivate: chuyển toàn bộ Product của Merchant
     * (ACTIVE + INACTIVE) gắn Category nguồn sang đích, để không còn
     * Product INACTIVE trỏ vào Category đã ngưng. Không nhận danh sách
     * chọn, không lẫn ngữ nghĩa danh sách rỗng của
     * {@link #reassignSelectedProducts}. Khóa Product theo productId
     * tăng dần trong transaction của caller; caller khóa Category
     * nguồn/đích (FOR UPDATE, categoryId tăng dần) trước khi gọi.
     */
    int reassignAllMerchantProducts(String merchantId, String fromCategoryId,
                                    String toCategoryId);
}
