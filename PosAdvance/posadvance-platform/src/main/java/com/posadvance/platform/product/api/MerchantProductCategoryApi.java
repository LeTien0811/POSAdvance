package com.posadvance.platform.product.api;

/**
 * Contract cũ đếm/chuyển sản phẩm theo danh mục, giữ tương thích caller
 * chưa migrate. Từ Commit 2a Category đợt 1 implementation ủy quyền
 * {@link ProductCategoryDependencyApi} trên assignment canonical;
 * logic mirror merchant_products.category_id đã bị xóa hẳn. Caller mới
 * dùng ProductCategoryDependencyApi (tách reassignSelectedProducts /
 * reassignAllMerchantProducts, breakdown dependency, GROUP BY count).
 *
 * @deprecated dùng {@link ProductCategoryDependencyApi}
 */
@Deprecated
public interface MerchantProductCategoryApi {

    /** Tổng Product của Merchant (ACTIVE + INACTIVE) gắn danh mục. */
    long countByMerchantAndCategory(String merchantId, String categoryId);

    /**
     * Chuyển toàn bộ sản phẩm của Merchant (ACTIVE + INACTIVE) từ danh
     * mục cũ sang mới trong transaction của caller; trả số đã chuyển.
     * actorMembershipId giữ chữ ký cũ, không còn ghi vào mirror.
     */
    int reassignCategory(String merchantId, String fromCategoryId,
                         String toCategoryId, String actorMembershipId);
}
