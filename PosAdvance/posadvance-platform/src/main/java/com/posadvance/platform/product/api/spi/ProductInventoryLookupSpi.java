package com.posadvance.platform.product.api.spi;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;

/**
 * SPI tra cứu tồn kho phục vụ hiển thị Product, do Inventory module cài đặt.
 *
 * <p>Mọi truy vấn đều lọc theo Merchant (và Store khi có) ngay trong truy
 * vấn dữ liệu; danh sách id do caller đưa chỉ là điều kiện lọc, không phải
 * quyền truy cập. Product/Store ngoài phạm vi Merchant bị loại khỏi kết quả.
 * Caller vẫn chịu trách nhiệm xác minh actor thuộc Merchant/Store yêu cầu
 * trước khi gọi.</p>
 */
public interface ProductInventoryLookupSpi {

    /**
     * Tóm tắt tồn của một Product tại một Store.
     * {@code reservedQuantity} để trống nghĩa là chưa có số liệu giữ chỗ đã
     * xác minh, không được hiểu là 0. Số lượng có thể âm khi tồn kho âm đã
     * được ghi nhận, nên contract không chặn giá trị âm.
     */
    record StockSummary(String productId, String storeId, BigDecimal onHandQuantity,
                        BigDecimal availableQuantity, BigDecimal reservedQuantity) {

        public StockSummary {
            if (productId == null || productId.isBlank() || storeId == null || storeId.isBlank()) {
                throw new IllegalArgumentException("productId and storeId are required");
            }
            if (onHandQuantity == null || availableQuantity == null) {
                throw new IllegalArgumentException("onHandQuantity and availableQuantity are required");
            }
        }
    }

    /** Tồn theo Product tại một Store của Merchant, khóa theo productId. */
    Map<String, StockSummary> getStoreStockSummaries(
            String merchantId, String storeId, Collection<String> productIds);

    /** Tổng tồn hiện có của Product trên toàn bộ Store của Merchant. */
    Map<String, BigDecimal> getMerchantTotalOnHandQuantities(
            String merchantId, Collection<String> productIds);

    /** Tồn ma trận Store × Product, khóa ngoài theo storeId, trong theo productId. */
    Map<String, Map<String, StockSummary>> getMatrixStockSummaries(
            String merchantId, Collection<String> storeIds, Collection<String> productIds);
}
