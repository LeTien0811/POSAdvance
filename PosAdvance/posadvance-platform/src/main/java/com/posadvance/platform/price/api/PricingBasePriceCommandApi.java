package com.posadvance.platform.price.api;

import java.math.BigDecimal;

/**
 * Đường ghi giá base một nguồn của module Price (Đợt 4 Commit 2b):
 * hấp thụ caller cũ {@code upsertSellingUnitPrice} của Product/UOM
 * về {@code merchant_product_base_prices} /
 * {@code store_product_base_prices} theo khóa canonical
 * {@code (merchantId, storeId nullable, productId, unitCode)}.
 * Không ghi {@code product_selling_unit_prices} nữa; bảng cũ chỉ
 * còn đọc đối soát tới commit dọn sau Owner UAT.
 *
 * <p>Caller chịu trách nhiệm xác minh WorkingContext/quyền và khóa
 * Product + dòng quy đổi FOR SHARE (ProductCatalogQueryApi) trong
 * cùng transaction trước khi gọi; implementation lấy advisory lock
 * Pricing theo scope, upsert một nguồn và ghi pricing_change_audit
 * cùng transaction. Giá 0 hợp lệ, giá âm/scale sai 400.</p>
 */
public interface PricingBasePriceCommandApi {

    record BasePriceResult(String priceId, String merchantId, String storeId,
            String productId, String unitCode, BigDecimal price,
            String currencyCode, long version, boolean created) {
    }

    /**
     * Upsert giá base Chuỗi Kinh Doanh ({@code storeId} null) hoặc
     * giá base riêng một Điểm Kinh Doanh thuộc Chuỗi đó.
     */
    BasePriceResult upsertBasePrice(String merchantId, String storeId,
            String productId, String unitCode, BigDecimal price,
            String currencyCode, String actorMembershipId,
            String contextType, String contextId, String reason);
}
