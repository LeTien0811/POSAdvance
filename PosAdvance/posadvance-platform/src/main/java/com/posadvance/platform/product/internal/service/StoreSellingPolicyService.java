package com.posadvance.platform.product.internal.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Store Selling Policy: ngoai le van hanh tung Product tai tung Store
 * (selling_enabled/pos_visible/display_order/local_note). Merchant
 * luon tu WorkingContext; khong co dong = duoc ban + hien thi POS.
 *
 * <p>Dot 3B Commit 1: khoa chuan hoa varchar, cot san pham la
 * product_id (truoc day merchant_product_id chua product_id/assignment
 * id dang UUID, da anh xa trong V5_143). Ownership san pham xac minh
 * qua merchant_product_assignment, khong qua bang mirror legacy.</p>
 */
@Service
@RequiredArgsConstructor
public class StoreSellingPolicyService implements com.posadvance.platform.product.api.StoreSellingPolicyApi {
    private final JdbcTemplate jdbc;
    // Ownership Merchant–Store thuoc Merchant module: xac minh qua Query API,
    // khong truy van truc tiep schema cua module khac tu Product.
    private final com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi merchantStores;

    public record SellingSetting(UUID storeId, UUID merchantProductId, boolean sellingEnabled,
            boolean posVisible, Integer displayOrder, String localNote, long version) {
        public SellingSetting(UUID storeId, UUID merchantProductId, boolean sellingEnabled) {
            this(storeId, merchantProductId, sellingEnabled, true, null, null, 0L);
        }
    }

    public record UpdateSelling(UUID storeId, UUID merchantProductId, boolean sellingEnabled,
            Boolean posVisible, Integer displayOrder, String localNote) {
        public UpdateSelling(UUID storeId, UUID merchantProductId, boolean sellingEnabled) {
            this(storeId, merchantProductId, sellingEnabled, null, null, null);
        }
    }

    /**
     * StoreId do client gui nen phai kiem tra thuoc dung Merchant cua
     * WorkingContext; xac minh qua MerchantStoreAssignmentApi, fail-closed.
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
                SELECT store_id, product_id, selling_enabled, pos_visible,
                       display_order, local_note, version
                FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ? ORDER BY product_id
                """, (rs, i) -> new SellingSetting(
                UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2)),
                rs.getBoolean(3), rs.getBoolean(4),
                rs.getObject(5, Integer.class), rs.getString(6), rs.getLong(7)),
                merchantId.toString(), storeId.toString());
    }

    @Transactional
    public SellingSetting update(UUID merchantId, UUID membershipId, UpdateSelling req) {
        if (merchantId == null || req == null || req.storeId() == null || req.merchantProductId() == null)
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Thiếu Merchant/Store/sản phẩm");
        // Ca Store lan san pham phai thuoc dung Merchant (WorkingContext).
        requireStoreOwnedByMerchant(merchantId, req.storeId());
        Boolean owned = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM product_schema.merchant_product_assignment
                               WHERE product_id = ? AND merchant_id = ?)
                """, Boolean.class, req.merchantProductId().toString(), merchantId.toString());
        if (!Boolean.TRUE.equals(owned))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm của Merchant");
        if (req.sellingEnabled()) {
            String productStatus = jdbc.queryForObject("""
                    SELECT status FROM product_schema.products WHERE product_id = ?
                    """, String.class, req.merchantProductId().toString());
            if (!"ACTIVE".equals(productStatus)) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.CONFLICT,
                        "PRODUCT_INACTIVE_CANNOT_ENABLE_SELLING");
            }
        }
        boolean posVisible = req.posVisible() == null || req.posVisible();
        String localNote = req.localNote() == null || req.localNote().isBlank()
                ? null : req.localNote().trim();
        if (localNote != null && localNote.length() > 500)
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Ghi chú tối đa 500 ký tự");
        jdbc.update("""
                INSERT INTO catalog_schema.store_product_selling_settings
                    (merchant_id, store_id, product_id, selling_enabled, pos_visible,
                     display_order, local_note, version, updated_by_membership_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?)
                ON CONFLICT (merchant_id, store_id, product_id)
                DO UPDATE SET selling_enabled = EXCLUDED.selling_enabled,
                              pos_visible = EXCLUDED.pos_visible,
                              display_order = EXCLUDED.display_order,
                              local_note = EXCLUDED.local_note,
                              version = catalog_schema.store_product_selling_settings.version + 1,
                              updated_by_membership_id = EXCLUDED.updated_by_membership_id,
                              updated_at = now()
                """, merchantId.toString(), req.storeId().toString(),
                req.merchantProductId().toString(), req.sellingEnabled(), posVisible,
                req.displayOrder(), localNote,
                membershipId == null ? null : membershipId.toString());
        return list(merchantId, req.storeId()).stream()
                .filter(s -> s.merchantProductId().equals(req.merchantProductId()))
                .findFirst()
                .orElseGet(() -> new SellingSetting(req.storeId(), req.merchantProductId(),
                        req.sellingEnabled(), posVisible, req.displayOrder(), localNote, 0L));
    }

    /** POS/checkout goi truoc khi ban: chi chan khi co dong tat tuong minh. */
    @Override
    public boolean isSellingEnabled(UUID merchantId, UUID storeId, UUID merchantProductId) {
        if (merchantId == null || storeId == null || merchantProductId == null)
            return false;
        List<Boolean> rows = jdbc.queryForList("""
                SELECT selling_enabled FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ? AND product_id = ?
                """, Boolean.class, merchantId.toString(), storeId.toString(),
                merchantProductId.toString());
        return rows.isEmpty() || Boolean.TRUE.equals(rows.get(0));
    }
}
