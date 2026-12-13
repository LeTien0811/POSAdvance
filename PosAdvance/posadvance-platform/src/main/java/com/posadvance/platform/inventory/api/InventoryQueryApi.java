package com.posadvance.platform.inventory.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;

/**
 * Public Contract for batch reading inventory balances across the Monolith.
 */
public interface InventoryQueryApi {

    /**
     * Lấy số dư tồn kho tức thời của danh sách sản phẩm tại một Store cụ thể.
     */
    Map<String, BigDecimal> getStockQuantitiesForStore(String merchantId, String storeId, Collection<String> productIds);

    /**
     * Lấy tổng tồn kho toàn bộ chuỗi theo từng sản phẩm của Merchant.
     */
    Map<String, BigDecimal> getTotalStockQuantitiesForMerchant(String merchantId, Collection<String> productIds);

    /**
     * Lấy tồn kho theo nhiều Store phục vụ Matrix View: Map<StoreId, Map<ProductId, StockQty>>.
     */
    Map<String, Map<String, BigDecimal>> getStockQuantitiesForStores(String merchantId, Collection<String> storeIds, Collection<String> productIds);
}

