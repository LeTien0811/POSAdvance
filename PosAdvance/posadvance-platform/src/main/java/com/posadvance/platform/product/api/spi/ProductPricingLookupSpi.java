package com.posadvance.platform.product.api.spi;

import com.posadvance.platform.product.api.enums.PriceSource;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * SPI tra cứu giá hiệu lực phục vụ hiển thị Product, do Price module cài đặt.
 *
 * <p>Giá luôn tính trong phạm vi Merchant (và Store khi có) đã được caller
 * xác minh với WorkingContext; Product ngoài Merchant không được trả giá.
 * Product chưa cấu hình giá phải vắng mặt hoặc mang giá trống theo contract
 * giá, không bao giờ bị trình bày thành giá 0.</p>
 */
public interface ProductPricingLookupSpi {

    /**
     * Tóm tắt giá hiệu lực của một Product. {@code effectivePrice} và
     * {@code priceSource} để trống khi chưa cấu hình giá; giá 0 đã cấu
     * hình (hàng tặng/miễn phí) hoặc kết quả khuyến mãi đều hợp lệ và
     * phân biệt với chưa cấu hình bằng effectivePrice null.
     */
    record EffectivePriceSummary(String merchantProductId, BigDecimal effectivePrice,
                                 String currencyCode, PriceSource priceSource,
                                 boolean hasPromotion, String promotionName) {

        public EffectivePriceSummary {
            if (merchantProductId == null || merchantProductId.isBlank()
                    || currencyCode == null || currencyCode.isBlank()) {
                throw new IllegalArgumentException("merchantProductId and currencyCode are required");
            }
            if (effectivePrice != null && effectivePrice.signum() < 0) {
                throw new IllegalArgumentException("effectivePrice must not be negative");
            }
            if (hasPromotion && effectivePrice == null) {
                throw new IllegalArgumentException("promoted price evidence is incomplete");
            }
        }
    }

    /** Giá hiệu lực theo Product tại một Store, khóa theo productId. */
    Map<String, EffectivePriceSummary> getEffectiveBatchPrices(
            String merchantId, String storeId, Collection<String> productIds);

    /** Giá hiệu lực theo Product ở phạm vi Merchant, khóa theo productId. */
    Map<String, EffectivePriceSummary> getMerchantBatchPrices(
            String merchantId, Collection<String> productIds);

    /** Giá ma trận Store × Product, khóa ngoài theo storeId, trong theo productId. */
    Map<String, Map<String, EffectivePriceSummary>> getMatrixBatchPrices(
            String merchantId, Collection<String> storeIds, Collection<String> productIds);

    /** Danh sách Product đã cấu hình giá trong phạm vi Merchant/Store. */
    List<String> getConfiguredProductIds(String merchantId, String storeId);
}
