package com.posadvance.platform.product.api;

import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductSummaryView;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomKey;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomView;

import java.util.Collection;
import java.util.Map;

/**
 * Tra cứu Product/UOM thuần của module Product cho module Price
 * (PricingUnitResolver): tóm tắt theo lô và xác minh + khóa FOR
 * SHARE cặp (Product, đơn vị) trong transaction ghi của caller.
 *
 * <p>Contract này cố ý tách khỏi {@link ProductCatalogQueryApi}:
 * implementation của nó không phụ thuộc ProductPricingLookupSpi/giá,
 * nên đường ghi giá không tạo vòng bean PriceCalculationService ->
 * PricingUnitResolver -> ProductCatalogQueryApiImpl ->
 * ProductPricingLookupSpiImpl -> PriceCalculationService. Ngữ nghĩa
 * tenant/empty-guard/khóa giống hệt hai phương thức tương ứng của
 * ProductCatalogQueryApi (cùng một implementation lõi).</p>
 */
public interface ProductUomQueryApi {

    /** Tóm tắt Product của đúng Merchant (initial_product=false). */
    Map<String, ProductSummaryView> findSummariesByIds(
            String merchantId, Collection<String> productIds);

    /**
     * Xác minh cặp (Product, đơn vị); trong transaction ghi của
     * caller còn khóa FOR SHARE (thứ tự khóa Product tăng dần rồi
     * dòng quy đổi). Caller preview/read trong transaction readOnly
     * chỉ xác minh không khóa vì PostgreSQL cấm FOR SHARE ở đó.
     * Input rỗng trả Map.of().
     */
    Map<ProductUomKey, ProductUomView> validateProductUomForTransaction(
            String merchantId, Collection<ProductUomKey> keys);
}
