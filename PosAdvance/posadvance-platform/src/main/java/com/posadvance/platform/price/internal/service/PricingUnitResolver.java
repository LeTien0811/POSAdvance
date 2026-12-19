package com.posadvance.platform.price.internal.service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;

import lombok.RequiredArgsConstructor;

/**
 * Phân giải đơn vị bán cho đường ghi giá Đợt 4 Commit 1.
 *
 * <p>Caller cũ không truyền unitCode thì giá thuộc đơn vị cơ sở của
 * sản phẩm (lấy qua ProductCatalogQueryApi của module Product, không
 * query chéo schema). Caller truyền unitCode tường minh thì xác minh
 * cặp (productId, unitCode) thuộc đúng Chuỗi Kinh Doanh và đang ACTIVE
 * qua {@code validateProductUomForTransaction} (FOR SHARE trong
 * transaction ghi của caller); không thuộc sản phẩm trả 400. Siết chặt
 * đầy đủ (advisory lock, expectedVersion) thuộc Commit 2b.</p>
 */
@Component
@RequiredArgsConstructor
public class PricingUnitResolver {

    private final ProductCatalogQueryApi productCatalogQueryApi;

    /**
     * @param requestedUnitCode unitCode caller truyền, null/rỗng = đơn vị cơ sở
     * @param fallbackBaseUnit  đơn vị cơ sở caller đã biết (vd summary cũ),
     *                          chỉ dùng khi catalog không trả được
     */
    public String resolveUnitCode(String merchantId, String productId,
                                  String requestedUnitCode, String fallbackBaseUnit) {
        String requested = normalize(requestedUnitCode);
        if (requested != null) {
            var validated = productCatalogQueryApi.validateProductUomForTransaction(
                    merchantId,
                    List.of(new ProductCatalogQueryApi.ProductUomKey(productId, requested)));
            if (!validated.containsKey(
                    new ProductCatalogQueryApi.ProductUomKey(productId, requested))) {
                throw new BusinessException(
                        "PRICE_UNIT_NOT_ON_PRODUCT: Đơn vị " + requested
                                + " chưa gắn trên sản phẩm hoặc không thuộc Chuỗi Kinh Doanh",
                        HttpStatus.BAD_REQUEST);
            }
            return requested;
        }
        String base = baseUnitOf(merchantId, productId);
        if (base == null) {
            base = normalize(fallbackBaseUnit);
        }
        if (base == null) {
            throw new BusinessException(
                    "PRICE_BASE_UNIT_UNRESOLVED: Không xác định được đơn vị cơ sở của sản phẩm "
                            + productId,
                    HttpStatus.BAD_REQUEST);
        }
        return base;
    }

    /** Đơn vị cơ sở theo lô (một lệnh gọi catalog, guard rỗng). */
    public Map<String, String> baseUnitsOf(String merchantId, Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        Map<String, String> result = new LinkedHashMap<>();
        productCatalogQueryApi.findSummariesByIds(merchantId, productIds)
                .forEach((id, summary) -> {
                    String base = normalize(summary.baseUomCode());
                    if (base != null) {
                        result.put(id, base);
                    }
                });
        return result;
    }

    private String baseUnitOf(String merchantId, String productId) {
        var summary = productCatalogQueryApi.findSummariesByIds(merchantId, List.of(productId))
                .get(productId);
        return summary == null ? null : normalize(summary.baseUomCode());
    }

    static String normalize(String unitCode) {
        if (unitCode == null || unitCode.isBlank()) {
            return null;
        }
        return unitCode.trim().toUpperCase(Locale.ROOT);
    }
}
