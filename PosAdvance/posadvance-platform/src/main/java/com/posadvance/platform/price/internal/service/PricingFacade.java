package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteResponse;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;

import java.math.BigDecimal;
import java.util.List;

/**
 * Facade cung cấp cổng giao tiếp nội bộ cho các module khác (Product, POS, Order)
 * để truy vấn giá bán lẻ, chiết khấu và báo giá tức thời.
 */
public interface PricingFacade {

    /**
     * Báo giá tức thời cho 1 sản phẩm bán tại cửa hàng (GetPriceOnSale)
     */
    PriceQuoteResponse getPriceOnSale(String storeId, String merchantProductId, BigDecimal quantity);

    /**
     * Báo giá hàng loạt lên tới 100 sản phẩm cho giỏ hàng / POS (GetPriceProducts)
     */
    PriceBatchQuoteResponse getPriceProducts(String storeId, List<PriceBatchQuoteRequest.ItemQuote> items);

    /**
     * Lấy giá gốc nhanh nhất của sản phẩm tại cửa hàng
     */
    BigDecimal getBasePrice(String merchantProductId, String storeId);
}
