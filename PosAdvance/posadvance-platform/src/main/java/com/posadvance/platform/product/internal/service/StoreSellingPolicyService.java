package com.posadvance.platform.product.internal.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Store Selling Policy: bật/tắt bán từng Product tại từng Store.
 * Merchant luôn từ WorkingContext; mặc định không có dòng là được bán.
 */
@Service
@RequiredArgsConstructor
public class StoreSellingPolicyService implements com.posadvance.platform.product.api.StoreSellingPolicyApi {
    private final JdbcTemplate jdbc;
    // Ownership Merchant–Store thuộc Merchant module: xác minh qua Query API,
    // không truy vấn trực tiếp schema của module khác từ Product.
    private final com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi merchantStores;

    public record SellingSetting(UUID storeId, UUID merchantProductId, boolean sellingEnabled) {
    }

    public record UpdateSelling(UUID storeId, UUID merchantProductId, boolean sellingEnabled) {
    }

    /**
     * StoreId do client gửi (query/body) nên phải kiểm tra thuộc đúng Merchant
     * của WorkingContext; nếu không, actor Merchant A có thể đọc/ghi chính
     * sách bán cho Store của Merchant B (dòng ghi mang merchant_id của A nhưng
     * store_id của B, làm sai lệch dữ liệu và che lỗi phân quyền Store).
     * Xác minh qua MerchantStoreAssignmentApi (module sở hữu), fail-closed.
     */
    private void requireStoreOwnedByMerchant(UUID merchantId, UUID storeId) {
        boolean owned = merchantStores.existsActiveStoreForMerchant(
                merchantId.toString(), storeId.toString());
        if (!owned)
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND, "Không tìm thấy cửa hàng của Merchant");
    }

    public List<SellingSetting> list(UUID merchantId, UUID storeId) {
        if (merchantId == null || storeId == null)
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Thiếu Merchant/Store");
        requireStoreOwnedByMerchant(merchantId, storeId);
        return jdbc.query("""
                SELECT store_id, merchant_product_id, selling_enabled
                FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ? ORDER BY merchant_product_id
                """, (rs, i) -> new SellingSetting(rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class), rs.getBoolean(3)), merchantId, storeId);
    }

    @Transactional
    public SellingSetting update(UUID merchantId, UUID membershipId, UpdateSelling req) {
        if (merchantId == null || req == null || req.storeId() == null || req.merchantProductId() == null)
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Thiếu Merchant/Store/sản phẩm");
        // Cả Store lẫn sản phẩm phải thuộc đúng Merchant (WorkingContext):
        // không tạo chính sách cho Store/sản phẩm của Merchant khác.
        requireStoreOwnedByMerchant(merchantId, req.storeId());
        Boolean owned = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM product_schema.merchant_products
                               WHERE id = ? AND merchant_id = ?)
                """, Boolean.class, req.merchantProductId(), merchantId);
        if (!Boolean.TRUE.equals(owned))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm của Merchant");
        jdbc.update("""
                INSERT INTO catalog_schema.store_product_selling_settings
                    (merchant_id, store_id, merchant_product_id, selling_enabled, updated_by_membership_id)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (merchant_id, store_id, merchant_product_id)
                DO UPDATE SET selling_enabled = EXCLUDED.selling_enabled,
                              updated_by_membership_id = EXCLUDED.updated_by_membership_id,
                              updated_at = now()
                """, merchantId, req.storeId(), req.merchantProductId(), req.sellingEnabled(), membershipId);
        return new SellingSetting(req.storeId(), req.merchantProductId(), req.sellingEnabled());
    }

    /** POS/checkout gọi trước khi bán: chỉ chặn khi có dòng tắt tường minh. */
    @Override
    public boolean isSellingEnabled(UUID merchantId, UUID storeId, UUID merchantProductId) {
        if (merchantId == null || storeId == null || merchantProductId == null)
            return false;
        List<Boolean> rows = jdbc.queryForList("""
                SELECT selling_enabled FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ? AND merchant_product_id = ?
                """, Boolean.class, merchantId, storeId, merchantProductId);
        return rows.isEmpty() || Boolean.TRUE.equals(rows.get(0));
    }
}
