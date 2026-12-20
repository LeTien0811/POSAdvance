package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductSummaryView;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomKey;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomView;
import com.posadvance.platform.product.api.ProductUomQueryApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tra cứu Product/UOM thuần của module Product: tóm tắt theo lô và
 * xác minh + khóa FOR SHARE cặp (Product, đơn vị) cho giao dịch.
 * Bean này cố ý KHÔNG phụ thuộc ProductPricingLookupSpi/giá, để
 * PricingUnitResolver (module Price) dùng trực tiếp mà không tạo
 * vòng bean PriceCalculationService -> PricingUnitResolver ->
 * ProductCatalogQueryApiImpl -> ProductPricingLookupSpiImpl ->
 * PriceCalculationService. ProductCatalogQueryApiImpl ủy quyền hai
 * phương thức này sang đây và dùng chung hàm phụ trợ cùng package.
 */
@Service
@RequiredArgsConstructor
public class ProductUomQueryApiImpl implements ProductUomQueryApi {

    private final JdbcTemplate jdbc;
    private final ProductCategoryAssignmentQueryApi categoryAssignments;
    private final CategoryQueryApi categoryQueryApi;
    private final UnitOfMeasureApi unitOfMeasureApi;
    private final VatClassificationApi vatClassificationApi;
    private final CurrentActorContextProvider actorProvider;


    /**
     * Actor thuộc Merchant khác merchantId yêu cầu thì 403; actor
     * SYSTEM/nội bộ không có Merchant vẫn bị giới hạn bởi SQL đã lọc
     * assignment đúng Merchant và tự chịu trách nhiệm phân quyền.
     */
    private void requireActorMerchantMatches(String merchantId) {
        CurrentActorContext actor;
        try {
            actor = actorProvider.current();
        } catch (RuntimeException ex) {
            return;
        }
        if (actor != null && actor.merchantId() != null && !actor.merchantId().isBlank()
                && !actor.merchantId().trim().equals(merchantId)) {
            throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    @Override
    public boolean actorMerchantMatches(String merchantId) {
        try {
            CurrentActorContext actor = actorProvider.current();
            return actor != null && actor.merchantId() != null
                    && actor.merchantId().trim().equals(merchantId);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override
    public String requireMerchantId(String merchantId) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String normalized = merchantId.trim();
        requireActorMerchantMatches(normalized);
        return normalized;
    }

    private List<String> normalizeIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return ids.stream().filter(id -> id != null && !id.isBlank())
                .map(String::trim).distinct().toList();
    }

    String placeholders(int size) {
        return String.join(",", Collections.nCopies(size, "?"));
    }

    // --- Hàm phụ trợ: đọc cột từ queryForList ---

    String str(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value == null ? null : value.toString();
    }

    boolean bool(Map<String, Object> row, String column, boolean fallback) {
        Object value = row.get(column);
        return value instanceof Boolean b ? b : fallback;
    }

    BigDecimal decimal(Map<String, Object> row, String column) {
        Object value = row.get(column);
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        return value instanceof Number n ? new BigDecimal(n.toString()) : null;
    }

    long longVal(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value instanceof Number n ? n.longValue() : 0L;
    }

    Integer intVal(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value instanceof Number n ? n.intValue() : null;
    }

    // --- Hàm phụ trợ: enrich summaries theo lô ---

    static final String PRODUCT_COLUMNS = """
            p.product_id, p.name, p.description, p.image_url, p.base_uom_code,
            p.vat_classification_code, p.product_kind, p.status, p.version,
            mpa.merchant_id, mpa.sku, mpa.track_inventory, mpa.source_product_id,
            base.barcode AS base_barcode
            """;

    @Override
    public Map<String, ProductSummaryView> enrichSummaries(
            String merchantId, List<Map<String, Object>> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        List<String> productIds = rows.stream().map(r -> str(r, "product_id")).toList();
        Map<String, String> categoryIdByProduct = new HashMap<>();
        for (ProductCategoryDto dto : categoryAssignments.getByProductIds(productIds)) {
            // Mot Category canonical moi Product; trung thi giu dong dau
            // tien deterministic theo thu tu API tra ve.
            categoryIdByProduct.putIfAbsent(dto.productId(), dto.categoryId());
        }
        Set<String> categoryIds = categoryIdByProduct.values().stream()
                .filter(id -> id != null && !id.isBlank()).collect(Collectors.toSet());
        // Category summary scope theo actor Merchant (contract Category
        // dot 1); caller noi bo khong actor nhan categoryId, summary null.
        Map<String, CategorySummaryView> categories = categoryIds.isEmpty()
                || !actorMerchantMatches(merchantId)
                ? Map.of()
                : categoryQueryApi.findSummariesByIds(categoryIds);
        Set<String> uomCodes = rows.stream().map(r -> str(r, "base_uom_code"))
                .filter(c -> c != null && !c.isBlank()).collect(Collectors.toSet());
        Map<String, UnitDto> uoms = uomCodes.isEmpty()
                ? Map.of() : unitOfMeasureApi.findSummariesByCodes(merchantId, uomCodes);
        Set<String> vatCodes = rows.stream().map(r -> str(r, "vat_classification_code"))
                .filter(c -> c != null && !c.isBlank()).collect(Collectors.toSet());
        Map<String, VatSummaryView> vats = vatCodes.isEmpty()
                ? Map.of() : vatClassificationApi.findSummariesByCodes(vatCodes);

        Map<String, ProductSummaryView> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String productId = str(row, "product_id");
            String categoryId = categoryIdByProduct.get(productId);
            String baseUomCode = str(row, "base_uom_code");
            String vatCode = str(row, "vat_classification_code");
            result.put(productId, new ProductSummaryView(
                    productId,
                    str(row, "merchant_id"),
                    str(row, "name"),
                    str(row, "description"),
                    str(row, "image_url"),
                    str(row, "sku"),
                    str(row, "base_barcode"),
                    baseUomCode,
                    vatCode,
                    str(row, "product_kind"),
                    str(row, "status"),
                    bool(row, "track_inventory", false),
                    str(row, "source_product_id"),
                    categoryId,
                    categoryId == null ? null : categories.get(categoryId),
                    baseUomCode == null ? null
                            : uoms.get(baseUomCode.trim().toUpperCase(Locale.ROOT)),
                    vatCode == null ? null
                            : vats.get(vatCode.trim().toUpperCase(Locale.ROOT)),
                    longVal(row, "version")));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, ProductSummaryView> findSummariesByIds(
            String merchantId, Collection<String> productIds) {
        List<String> ids = normalizeIds(productIds);
        if (ids.isEmpty()) {
            return Map.of();
        }
        String merchant = requireMerchantId(merchantId);
        List<Object> params = new ArrayList<>();
        params.add(merchant);
        params.addAll(ids);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT %s
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                LEFT JOIN product_schema.product_unit_conversions base
                  ON base.merchant_id = mpa.merchant_id
                 AND base.product_id = p.product_id AND base.is_base
                WHERE p.initial_product = false
                  AND p.product_id IN (%s)
                """.formatted(PRODUCT_COLUMNS, placeholders(ids.size())),
                params.toArray());
        return enrichSummaries(merchant, rows);
    }

    @Override
    @Transactional
    public Map<ProductUomKey, ProductUomView> validateProductUomForTransaction(
            String merchantId, Collection<ProductUomKey> keys) {
        if (keys == null || keys.isEmpty()) {
            return Map.of();
        }
        List<ProductUomKey> normalized = keys.stream()
                .filter(k -> k != null && k.productId() != null && !k.productId().isBlank()
                        && k.uomCode() != null && !k.uomCode().isBlank())
                .map(k -> new ProductUomKey(k.productId().trim(),
                        k.uomCode().trim().toUpperCase(Locale.ROOT)))
                .distinct().toList();
        if (normalized.isEmpty()) {
            return Map.of();
        }
        String merchant = requireMerchantId(merchantId);
        List<String> productIds = normalized.stream().map(ProductUomKey::productId)
                .distinct().sorted().toList();
        List<String> uomCodes = normalized.stream().map(ProductUomKey::uomCode)
                .distinct().toList();

        // Khoa FOR SHARE Product tang dan roi dong quy doi trong
        // transaction ghi cua caller: ngung Product/dong quy doi (FOR
        // UPDATE) khong chen giua validate va ghi giao dich. Luong
        // preview/read chay trong transaction readOnly (vd bulk
        // preview) thi PostgreSQL cam SELECT ... FOR SHARE
        // (25006), nen chi xac minh khong khoa; commit bulk van
        // khoa lai trong transaction ghi truoc khi ghi gia.
        boolean lockForShare =
                !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        String productLockClause = lockForShare ? "FOR SHARE OF p" : "";
        String conversionLockClause = lockForShare ? "FOR SHARE" : "";
        List<Object> productParams = new ArrayList<>();
        productParams.add(merchant);
        productParams.addAll(productIds);
        Map<String, Map<String, Object>> products = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT p.product_id, p.status, p.product_kind,
                       p.vat_classification_code, p.base_uom_code, p.version
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                WHERE p.initial_product = false
                  AND p.product_id IN (%s)
                ORDER BY p.product_id ASC
                %s
                """.formatted(placeholders(productIds.size()), productLockClause),
                productParams.toArray())) {
            products.put(str(row, "product_id"), row);
        }
        if (products.isEmpty()) {
            return Map.of();
        }
        List<Object> conversionParams = new ArrayList<>();
        conversionParams.add(merchant);
        conversionParams.addAll(productIds);
        conversionParams.addAll(uomCodes);
        Map<ProductUomKey, Map<String, Object>> conversions = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT product_id, upper(selling_unit_code) AS uom_code,
                       base_unit_code, conversion_factor, barcode, is_base, version
                FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND status = 'ACTIVE'
                  AND product_id IN (%s)
                  AND upper(selling_unit_code) IN (%s)
                ORDER BY product_id ASC, selling_unit_code ASC
                %s
                """.formatted(placeholders(productIds.size()),
                        placeholders(uomCodes.size()), conversionLockClause),
                conversionParams.toArray())) {
            conversions.put(new ProductUomKey(
                    str(row, "product_id"), str(row, "uom_code")), row);
        }

        Map<ProductUomKey, ProductUomView> result = new LinkedHashMap<>();
        for (ProductUomKey key : normalized) {
            Map<String, Object> product = products.get(key.productId());
            Map<String, Object> conversion = conversions.get(key);
            if (product == null || conversion == null
                    || !"ACTIVE".equals(str(product, "status"))) {
                continue;
            }
            BigDecimal factor = decimal(conversion, "conversion_factor");
            if (factor == null || factor.compareTo(BigDecimal.ONE) < 0) {
                continue;
            }
            result.put(key, new ProductUomView(
                    key.productId(),
                    merchant,
                    key.uomCode(),
                    str(conversion, "base_unit_code"),
                    factor,
                    bool(conversion, "is_base", false),
                    str(conversion, "barcode"),
                    str(product, "status"),
                    str(product, "product_kind"),
                    str(product, "vat_classification_code"),
                    longVal(conversion, "version"),
                    longVal(product, "version")));
        }
        return Map.copyOf(result);
    }

}
