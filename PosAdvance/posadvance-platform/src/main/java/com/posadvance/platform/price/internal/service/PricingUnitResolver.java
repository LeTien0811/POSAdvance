package com.posadvance.platform.price.internal.service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.product.api.ProductUomQueryApi;

import lombok.RequiredArgsConstructor;

/**
 * Phân giải đơn vị bán cho đường ghi giá Đợt 4 Commit 1.
 *
 * <p>Caller cũ không truyền unitCode thì giá thuộc đơn vị cơ sở của
 * sản phẩm (lấy qua ProductUomQueryApi thuần của module Product,
 * không gọi SPI giá nên không vòng bean product <-> price, không
 * query chéo schema). Caller truyền unitCode tường minh thì xác minh
 * cặp (productId, unitCode) thuộc đúng Chuỗi Kinh Doanh và đang ACTIVE
 * qua {@code validateProductUomForTransaction} (FOR SHARE trong
 * transaction ghi của caller); không thuộc sản phẩm trả 400. Siết chặt
 * đầy đủ (advisory lock, expectedVersion) thuộc Commit 2b.</p>
 */
@Component
@RequiredArgsConstructor
public class PricingUnitResolver {

    private final ProductUomQueryApi productUomQueryApi;

    /**
     * @param requestedUnitCode unitCode caller truyền, null/rỗng = đơn vị cơ sở
     * @param fallbackBaseUnit  đơn vị cơ sở caller đã biết (vd summary cũ),
     *                          chỉ dùng khi catalog không trả được
     */
    public String resolveUnitCode(String merchantId, String productId,
                                  String requestedUnitCode, String fallbackBaseUnit) {
        String requested = normalize(requestedUnitCode);
        if (requested != null) {
            validateProductUnit(merchantId, productId, requested);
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
        // Commit 2b: cả đường đơn vị cơ sở cũng khóa FOR SHARE +
        // xác minh ACTIVE trước khi ghi, không chỉ đơn vị tường minh.
        validateProductUnit(merchantId, productId, base);
        return base;
    }

    /** Đơn vị cơ sở theo lô (một lệnh gọi catalog, guard rỗng). */
    public Map<String, String> baseUnitsOf(String merchantId, Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        Map<String, String> result = new LinkedHashMap<>();
        productUomQueryApi.findSummariesByIds(merchantId, productIds)
                .forEach((id, summary) -> {
                    String base = normalize(summary.baseUomCode());
                    if (base != null) {
                        result.put(id, base);
                    }
                });
        return result;
    }

    /**
     * Xác minh + khóa FOR SHARE một cặp (sản phẩm, đơn vị) thuộc
     * đúng Chuỗi Kinh Doanh và ACTIVE (Commit 2b): sản phẩm của
     * Chuỗi khác/không tồn tại 404 anti-enumeration, sản phẩm chưa
     * ACTIVE 409, đơn vị không gắn trên sản phẩm 400.
     */
    public void validateProductUnit(String merchantId, String productId, String unitCode) {
        validateProductUnits(merchantId,
                List.of(new ProductCatalogQueryApi.ProductUomKey(productId, unitCode)));
    }

    /**
     * Bản theo lô: khóa Product productId tăng dần rồi dòng quy đổi
     * (thứ tự trong ProductCatalogQueryApi), trước advisory lock
     * Pricing ở caller. Một cặp lỗi thì ném rõ cặp đó, caller
     * rollback toàn lô.
     */
    public void validateProductUnits(String merchantId,
            java.util.Collection<ProductCatalogQueryApi.ProductUomKey> keys) {
        if (keys == null || keys.isEmpty()) {
            return;
        }
        List<ProductCatalogQueryApi.ProductUomKey> normalized = keys.stream()
                .map(k -> new ProductCatalogQueryApi.ProductUomKey(
                        k.productId() == null ? null : k.productId().trim(),
                        normalize(k.uomCode())))
                .distinct()
                .sorted(java.util.Comparator
                        .comparing(ProductCatalogQueryApi.ProductUomKey::productId,
                                java.util.Comparator.nullsFirst(
                                        java.util.Comparator.naturalOrder()))
                        .thenComparing(ProductCatalogQueryApi.ProductUomKey::uomCode,
                                java.util.Comparator.nullsFirst(
                                        java.util.Comparator.naturalOrder())))
                .toList();
        Set<String> productIds = normalized.stream()
                .map(ProductCatalogQueryApi.ProductUomKey::productId)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toSet());
        var summaries = productIds.isEmpty() ? Map.<String,
                ProductCatalogQueryApi.ProductSummaryView>of()
                : productUomQueryApi.findSummariesByIds(merchantId, productIds);
        var validated = productUomQueryApi.validateProductUomForTransaction(
                merchantId, normalized);
        for (var key : normalized) {
            var summary = key.productId() == null ? null : summaries.get(key.productId());
            if (summary == null) {
                throw new BusinessException(
                        "Không tìm thấy sản phẩm thuộc Chuỗi Kinh Doanh: " + key.productId(),
                        HttpStatus.NOT_FOUND, "PRICE_PRODUCT_NOT_FOUND");
            }
            if (!"ACTIVE".equals(summary.status())) {
                throw new BusinessException(
                        "Sản phẩm " + key.productId() + " chưa ở trạng thái đang hoạt động; "
                                + "kích hoạt sản phẩm trước khi cấu hình giá.",
                        HttpStatus.CONFLICT, "PRICE_PRODUCT_INACTIVE");
            }
            if (key.uomCode() == null || !validated.containsKey(key)) {
                throw new BusinessException(
                        "Đơn vị " + key.uomCode()
                                + " chưa gắn trên sản phẩm " + key.productId()
                                + " hoặc không còn đang hoạt động.",
                        HttpStatus.BAD_REQUEST, "PRICE_UNIT_NOT_ON_PRODUCT");
            }
        }
    }

    private String baseUnitOf(String merchantId, String productId) {
        var summary = productUomQueryApi.findSummariesByIds(merchantId, List.of(productId))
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
