package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.product.api.ProductRestockPolicyApi;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chính sách nhập lại kho cho hàng bán bị trả lại.
 *
 * <p>Chỉ Product hàng hóa đang hoạt động, thuộc đúng Chuỗi Kinh Doanh và có
 * theo dõi tồn kho mới được nhập lại. Tình trạng hàng tốt do luồng kiểm tra
 * trả hàng xác nhận trước khi gọi chính sách này; Product dịch vụ, hàng
 * không theo dõi tồn, Product ngừng hoạt động hoặc lệch Chuỗi đều bị chặn.</p>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductRestockPolicyApiImpl implements ProductRestockPolicyApi {

    static final String POLICY_VERSION = "RESTOCK_V1_ACTIVE_TRACKED_GOODS";

    private final MerchantProductQueryApi merchantProducts;

    @Override
    public Decision evaluate(String merchantId, String storeId, String merchantProductId) {
        if (isBlank(merchantId) || isBlank(storeId) || isBlank(merchantProductId)) {
            throw new IllegalArgumentException("merchantId, storeId and merchantProductId are required");
        }
        String merchant = merchantId.trim();
        String store = storeId.trim();
        String productId = merchantProductId.trim();
        boolean allowed = merchantProducts.getProductSummary(merchant, productId)
                .filter(product -> merchant.equals(product.merchantId()))
                .filter(product -> productId.equals(product.productId()))
                .filter(product -> product.isActive())
                .filter(product -> Boolean.TRUE.equals(product.trackInventory()))
                .filter(product -> "GOODS".equals(product.productKind()))
                .isPresent();
        return new Decision(allowed, merchant, store, productId, POLICY_VERSION);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
