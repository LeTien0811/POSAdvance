package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.InventoryTransactionQueryApi;
import com.posadvance.platform.order.api.OrderTransactionQueryApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.product.api.ProductUomQueryApi;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.product.api.spi.ProductPricingLookupSpi;
import com.posadvance.platform.product.api.spi.ProductPricingLookupSpi.EffectivePriceSummary;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureStore;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Cài đặt {@link ProductCatalogQueryApi} (Đợt 3B Commit 2a). Chỉ query
 * schema của module product (product_schema + store setting ở
 * catalog_schema theo tiền lệ StoreSellingPolicyService); Category,
 * UOM, VAT, giá, giao dịch order/inventory đi qua Java Query API của
 * module sở hữu, không query chéo schema, không import internal của
 * module khác. Đợt 4 Commit 2a: giá đúng từng đơn vị qua
 * PricingQueryApi của module Price (một lệnh gọi lô/trang, bốn tầng
 * ADR-PRICING-004); giá hiển thị đơn vị cơ sở kèm khuyến mãi qua
 * ProductPricingLookupSpi như trước. Tra cứu Product/UOM thuần nằm ở
 * ProductUomQueryApiImpl (không gọi SPI giá) để PricingUnitResolver
 * không kéo vòng bean product <-> price.
 *
 * <p>Số query cố định: summaries = 1 Product + 1 assignment Category
 * + 1 Category summary + tối đa 2 UOM summary + 1 VAT summary;
 * catalog Điểm = count + trang + 1 quy đổi + batch summaries + 1 giá
 * SPI; không tăng theo số sản phẩm trên trang (zero N+1).</p>
 */
@Service
@RequiredArgsConstructor
public class ProductCatalogQueryApiImpl implements ProductCatalogQueryApi {

    private static final String PRICE_NOT_CONFIGURED = "PRICE_NOT_CONFIGURED";
    private static final String PRICE_CONFIGURED = "CONFIGURED";
    private static final int MAX_PAGE_SIZE = 100;

    private final JdbcTemplate jdbc;
    private final ProductCategoryAssignmentQueryApi categoryAssignments;
    private final CategoryQueryApi categoryQueryApi;
    private final ProductPricingLookupSpi pricingLookup;
    private final UnitOfMeasureStore unitStore;
    private final OrderTransactionQueryApi orderTransactions;
    private final InventoryTransactionQueryApi inventoryTransactions;
    // Tra cứu Product/UOM thuần (không gọi SPI giá): ủy quyền
    // findSummariesByIds/validateProductUomForTransaction và dùng
    // chung hàm phụ trợ, cắt vòng bean product <-> price.
    private final ProductUomQueryApi uomQuery;

    // Đợt 4 Commit 2a: field-inject, không đổi constructor hiện hữu.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingQueryApi pricingQueryApi;


    // --- Hàm phụ trợ đọc cột queryForList (trước đây mượn của
    // ProductUomQueryApiImpl; giữ local để constructor chỉ phụ thuộc
    // interface ProductUomQueryApi, mock bean trong PgTest thay được) ---

    private static String placeholders(int size) {
        return String.join(",", Collections.nCopies(size, "?"));
    }

    private static String str(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value == null ? null : value.toString();
    }

    private static boolean bool(Map<String, Object> row, String column, boolean fallback) {
        Object value = row.get(column);
        return value instanceof Boolean b ? b : fallback;
    }

    private static BigDecimal decimal(Map<String, Object> row, String column) {
        Object value = row.get(column);
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        return value instanceof Number n ? new BigDecimal(n.toString()) : null;
    }

    private static long longVal(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value instanceof Number n ? n.longValue() : 0L;
    }

    private static Integer intVal(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value instanceof Number n ? n.intValue() : null;
    }

    private PricingQueryApi pricingQuery() {
        if (pricingQueryApi == null) {
            throw new BusinessException("PRICE_PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        return pricingQueryApi;
    }

    private void uomLinesFor(
            String merchantId, List<String> productIds,
            Map<String, List<ProductUomLine>> byProduct) {
        // Mot query quy doi ACTIVE cho ca trang/lo, guard rong o caller.
        String sql = """
                SELECT c.product_id, c.selling_unit_code, c.conversion_factor,
                       c.barcode, c.is_base, c.is_default_selling,
                       c.is_default_purchasing, c.status, c.version,
                       coalesce(u.display_name, mu.display_name) AS display_name,
                       coalesce(u.symbol, mu.symbol) AS symbol
                FROM product_schema.product_unit_conversions c
                LEFT JOIN product_schema.units_of_measure u
                       ON u.code = c.selling_unit_code
                LEFT JOIN product_schema.merchant_units mu
                       ON mu.merchant_id = c.merchant_id
                      AND mu.code = c.selling_unit_code
                WHERE c.merchant_id = ? AND c.status = 'ACTIVE'
                  AND c.product_id IN (%s)
                ORDER BY c.conversion_factor ASC, c.selling_unit_code ASC
                """.formatted(placeholders(productIds.size()));
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        params.addAll(productIds);
        for (Map<String, Object> row : jdbc.queryForList(sql, params.toArray())) {
            byProduct.computeIfAbsent(str(row, "product_id"), k -> new ArrayList<>())
                    .add(new ProductUomLine(
                            str(row, "selling_unit_code"),
                            str(row, "display_name"),
                            str(row, "symbol"),
                            decimal(row, "conversion_factor"),
                            str(row, "barcode"),
                            bool(row, "is_base", false),
                            bool(row, "is_default_selling", false),
                            bool(row, "is_default_purchasing", false),
                            str(row, "status"),
                            longVal(row, "version")));
        }
    }

    private EffectivePriceSummary basePrice(
            Map<String, EffectivePriceSummary> prices, String productId) {
        return prices == null ? null : prices.get(productId);
    }

    // --- Nghiệp vụ chính ---

    @Override
    public Map<String, ProductSummaryView> findSummariesByIds(
            String merchantId, Collection<String> productIds) {
        return uomQuery.findSummariesByIds(merchantId, productIds);
    }
    @Override
    public Map<String, List<ProductUomLine>> findActiveUnitsByProductIds(
            String merchantId, Collection<String> productIds) {
        // Mot query quy doi ACTIVE cho ca lo san pham trong gio
        // (6B-1A-FIX2): FE dung dropdown doi don vi sau F5 ke ca khi
        // san pham khong nam tren trang catalog, khong N+1.
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<String> ids = productIds.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        String merchant = uomQuery.requireMerchantId(merchantId);
        Map<String, List<ProductUomLine>> byProduct = new HashMap<>();
        uomLinesFor(merchant, ids, byProduct);
        return byProduct;
    }

    public Optional<PosSellableView> findPosSellableByScanCode(
            String merchantId, String storeId, String scanCode) {
        if (scanCode == null || scanCode.isBlank()) {
            return Optional.empty();
        }
        String merchant = uomQuery.requireMerchantId(merchantId);
        String store = storeId == null ? "" : storeId.trim();
        String code = scanCode.trim();

        // 1. Barcode dong quy doi ACTIVE (index lower(barcode) V5_143).
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT %s,
                       c.selling_unit_code AS scanned_uom_code,
                       c.conversion_factor, c.barcode AS scanned_barcode,
                       c.is_base AS scanned_is_base, c.status AS conversion_status,
                       coalesce(s.selling_enabled, true) AS selling_enabled,
                       coalesce(s.pos_visible, true) AS pos_visible
                FROM product_schema.product_unit_conversions c
                JOIN product_schema.products p
                  ON p.product_id = c.product_id AND p.initial_product = false
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                LEFT JOIN product_schema.product_unit_conversions base
                  ON base.merchant_id = mpa.merchant_id
                 AND base.product_id = p.product_id AND base.is_base
                LEFT JOIN catalog_schema.store_product_selling_settings s
                  ON s.merchant_id = mpa.merchant_id AND s.store_id = ?
                 AND s.product_id = p.product_id
                WHERE c.merchant_id = ? AND c.status = 'ACTIVE'
                  AND lower(c.barcode) = lower(?)
                ORDER BY p.product_id ASC, c.selling_unit_code ASC
                LIMIT 2
                """.formatted(ProductUomQueryApiImpl.PRODUCT_COLUMNS), merchant, store, merchant, code);

        if (rows.isEmpty()) {
            // 2. Fallback SKU ve dong base (index lower(sku) V5_144).
            rows = jdbc.queryForList("""
                    SELECT %s,
                           coalesce(base.selling_unit_code, p.base_uom_code)
                               AS scanned_uom_code,
                           coalesce(base.conversion_factor, 1) AS conversion_factor,
                           base.barcode AS scanned_barcode,
                           true AS scanned_is_base,
                           base.status AS conversion_status,
                           coalesce(s.selling_enabled, true) AS selling_enabled,
                           coalesce(s.pos_visible, true) AS pos_visible
                    FROM product_schema.merchant_product_assignment mpa
                    JOIN product_schema.products p
                      ON p.product_id = mpa.product_id AND p.initial_product = false
                    LEFT JOIN product_schema.product_unit_conversions base
                      ON base.merchant_id = mpa.merchant_id
                     AND base.product_id = p.product_id AND base.is_base
                    LEFT JOIN catalog_schema.store_product_selling_settings s
                      ON s.merchant_id = mpa.merchant_id AND s.store_id = ?
                     AND s.product_id = p.product_id
                    WHERE mpa.merchant_id = ? AND lower(mpa.sku) = lower(?)
                    ORDER BY p.product_id ASC
                    LIMIT 2
                    """.formatted(ProductUomQueryApiImpl.PRODUCT_COLUMNS), store, merchant, code);
        }
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        if (rows.size() > 1) {
            // Du lieu ban trung barcode/SKU (unique bi bo qua o V5_143),
            // ke ca cung san pham khac don vi: fail-closed 409, khong
            // lay dai dong dau, khong fallback SKU/don vi co so.
            throw new BusinessException("PRODUCT_SCAN_CODE_AMBIGUOUS", HttpStatus.CONFLICT);
        }
        Map<String, Object> row = rows.get(0);
        ProductSummaryView product = uomQuery.enrichSummaries(merchant, List.of(row))
                .get(str(row, "product_id"));
        boolean baseUnit = bool(row, "scanned_is_base", false);
        boolean sellingEnabled = bool(row, "selling_enabled", true);
        boolean posVisible = bool(row, "pos_visible", true);
        String conversionStatus = str(row, "conversion_status");
        boolean effectiveSellable = "ACTIVE".equals(product.status())
                && (conversionStatus == null || "ACTIVE".equals(conversionStatus))
                && sellingEnabled && posVisible;

        // Giá đúng đơn vị quét trúng qua PricingQueryApi (một khóa);
        // đơn vị cơ sở giữ giá hiển thị kèm khuyến mãi qua SPI cũ.
        String scannedUomCode = str(row, "scanned_uom_code");
        if (scannedUomCode == null || scannedUomCode.isBlank()) {
            scannedUomCode = product.baseUomCode();
        }
        var priceKey = new PricingQueryApi.ProductUnitKey(
                product.productId(), scannedUomCode);
        PricingQueryApi.EffectivePriceView priceView = pricingQuery()
                .resolveEffectivePrices(merchant,
                        store.isEmpty() ? null : store, List.of(priceKey), null)
                .get(priceKey);
        boolean priceConfigured = priceView != null && priceView.configured();
        BigDecimal effectivePrice = priceConfigured ? priceView.price() : null;
        String currencyCode = priceView != null ? priceView.currency() : null;
        if (baseUnit && priceConfigured) {
            EffectivePriceSummary summaryPrice = basePrice(
                    pricingLookup.getEffectiveBatchPrices(
                            merchant, store.isEmpty() ? null : store,
                            List.of(product.productId())),
                    product.productId());
            if (summaryPrice != null && summaryPrice.effectivePrice() != null) {
                effectivePrice = summaryPrice.effectivePrice();
                currencyCode = summaryPrice.currencyCode();
            }
        }
        return Optional.of(new PosSellableView(
                product,
                str(row, "scanned_uom_code"),
                decimal(row, "conversion_factor"),
                str(row, "scanned_barcode"),
                baseUnit,
                sellingEnabled,
                posVisible,
                effectiveSellable,
                priceConfigured,
                priceConfigured ? PRICE_CONFIGURED : PRICE_NOT_CONFIGURED,
                priceConfigured ? effectivePrice : null,
                currencyCode,
                priceView != null && priceView.appliedTier() != null
                        ? priceView.appliedTier().name() : null,
                priceConfigured ? null : PRICE_NOT_CONFIGURED));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<StoreSellableItem> searchStoreSellableCatalog(StoreCatalogQuery query) {
        if (query == null || query.storeId() == null || query.storeId().isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String merchant = uomQuery.requireMerchantId(query.merchantId());
        String store = query.storeId().trim();
        int page = Math.max(0, query.page());
        int size = Math.min(Math.max(1, query.size()), MAX_PAGE_SIZE);
        String keyword = query.keyword() == null || query.keyword().isBlank()
                ? null : query.keyword().trim().toLowerCase(Locale.ROOT);
        String categoryId = query.categoryId() == null || query.categoryId().isBlank()
                ? null : query.categoryId().trim();

        // 6B-1-BE: danh muc ngung loc TRUOC phan trang o tang query.
        // Tap danh muc ACTIVE lay qua API module Category so huu
        // (SYSTEM dung chung + rieng cua dung Chuoi), khong query
        // trang thai category_schema tu Product. San pham gan danh
        // muc ngoai tap ACTIVE bi loai ngay trong SQL count + trang
        // nen totalElements khong dem thua, trang khong bi ngan.
        List<String> activeCategoryIds = categoryQueryApi
                .findActiveCatalogCategoriesForMerchant(merchant).stream()
                .map(CategorySummaryView::categoryId).toList();
        if (categoryId != null && !activeCategoryIds.contains(categoryId)) {
            return new PageResult<>(List.of(), 0L, page, size);
        }
        String inactiveCategoryFilter = activeCategoryIds.isEmpty()
                ? """
                  AND NOT EXISTS (
                        SELECT 1 FROM category_schema.merchant_categories_assignment a2
                        WHERE a2.product_id = p.product_id)
                  """
                : """
                  AND NOT EXISTS (
                        SELECT 1 FROM category_schema.merchant_categories_assignment a2
                        WHERE a2.product_id = p.product_id
                          AND a2.category_id NOT IN (%s))
                  """.formatted(placeholders(activeCategoryIds.size()));

        // Loc Merchant/ACTIVE/store setting/keyword/category TRUOC
        // phan trang trong SQL; keyword literal position() khong LIKE.
        String fromWhere = """
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                LEFT JOIN product_schema.product_unit_conversions base
                  ON base.merchant_id = mpa.merchant_id
                 AND base.product_id = p.product_id AND base.is_base
                LEFT JOIN catalog_schema.store_product_selling_settings s
                  ON s.merchant_id = mpa.merchant_id AND s.store_id = ?
                 AND s.product_id = p.product_id
                WHERE p.initial_product = false AND p.status = 'ACTIVE'
                  AND coalesce(s.selling_enabled, true)
                  AND coalesce(s.pos_visible, true)
                  AND (cast(? as varchar) is null
                       OR position(cast(? as varchar) in lower(p.name)) > 0
                       OR position(cast(? as varchar) in lower(coalesce(mpa.sku, ''))) > 0
                       OR EXISTS (SELECT 1
                                  FROM product_schema.product_unit_conversions c
                                  WHERE c.merchant_id = mpa.merchant_id
                                    AND c.product_id = p.product_id
                                    AND c.status = 'ACTIVE'
                                    AND position(cast(? as varchar) in
                                               lower(coalesce(c.barcode, ''))) > 0))
                  AND (cast(? as varchar) is null OR EXISTS (
                        SELECT 1 FROM category_schema.merchant_categories_assignment a
                        WHERE a.product_id = p.product_id
                          AND a.category_id = cast(? as varchar)))
                """ + inactiveCategoryFilter;
        List<Object> filterParams = new ArrayList<>(List.of(
                merchant, store,
                keyword == null ? "" : keyword, keyword == null ? "" : keyword,
                keyword == null ? "" : keyword, keyword == null ? "" : keyword,
                categoryId == null ? "" : categoryId,
                categoryId == null ? "" : categoryId));
        filterParams.addAll(activeCategoryIds);
        // cast(? as varchar) is null khong dung duoc voi param rong:
        // dung sentinel rong + dieu kien = '' thay null de PostgreSQL
        // suy duoc kieu tham so (bai hoc VAT legacy null DB_500).
        String filterSql = fromWhere
                .replace("cast(? as varchar) is null", "cast(? as varchar) = ''");
        Long total = jdbc.queryForObject(
                "SELECT count(DISTINCT p.product_id) " + filterSql,
                Long.class, filterParams.toArray());
        List<Object> pageParams = new ArrayList<>(filterParams);
        pageParams.add(size);
        pageParams.add(page * size);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT %s,
                       coalesce(s.selling_enabled, true) AS selling_enabled,
                       coalesce(s.pos_visible, true) AS pos_visible,
                       s.display_order
                %s
                ORDER BY s.display_order ASC NULLS LAST,
                         lower(p.name) ASC, p.product_id ASC
                LIMIT ? OFFSET ?
                """.formatted(ProductUomQueryApiImpl.PRODUCT_COLUMNS, filterSql), pageParams.toArray());
        if (rows.isEmpty()) {
            return new PageResult<>(List.of(), total == null ? 0L : total, page, size);
        }
        List<StoreSellableItem> items = buildStoreItems(merchant, store, rows);
        return new PageResult<>(items, total == null ? 0L : total, page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PosCategoryView> listStorePosCategories(
            String merchantId, String storeId) {
        if (storeId == null || storeId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String merchant = uomQuery.requireMerchantId(merchantId);
        String store = storeId.trim();
        List<CategorySummaryView> active = categoryQueryApi
                .findActiveCatalogCategoriesForMerchant(merchant);
        if (active.isEmpty()) {
            return List.of();
        }
        List<String> activeIds = active.stream()
                .map(CategorySummaryView::categoryId).toList();
        // Dem san pham ban duoc tai Diem theo danh muc: cung dieu kien
        // ACTIVE + selling_enabled + pos_visible nhu catalog POS, mot
        // query gom nhom cho ca danh sach, khong N+1.
        String sql = """
                SELECT a.category_id, count(DISTINCT p.product_id) AS product_count
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                LEFT JOIN catalog_schema.store_product_selling_settings s
                  ON s.merchant_id = mpa.merchant_id AND s.store_id = ?
                 AND s.product_id = p.product_id
                JOIN category_schema.merchant_categories_assignment a
                  ON a.product_id = p.product_id
                WHERE p.initial_product = false AND p.status = 'ACTIVE'
                  AND coalesce(s.selling_enabled, true)
                  AND coalesce(s.pos_visible, true)
                  AND a.category_id IN (%s)
                GROUP BY a.category_id
                """.formatted(placeholders(activeIds.size()));
        List<Object> params = new ArrayList<>(List.of(merchant, store));
        params.addAll(activeIds);
        Map<String, Long> counts = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList(sql, params.toArray())) {
            counts.put(str(row, "category_id"),
                    longVal(row, "product_count"));
        }
        return active.stream()
                .filter(c -> counts.getOrDefault(c.categoryId(), 0L) > 0)
                .map(c -> new PosCategoryView(c.categoryId(), c.code(), c.name(),
                        c.sortOrder(), counts.get(c.categoryId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoreSellableItem> findStoreSellableItem(
            String merchantId, String storeId, String productId) {
        if (storeId == null || storeId.isBlank()
                || productId == null || productId.isBlank()) {
            return Optional.empty();
        }
        String merchant = uomQuery.requireMerchantId(merchantId);
        String store = storeId.trim();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT %s,
                       coalesce(s.selling_enabled, true) AS selling_enabled,
                       coalesce(s.pos_visible, true) AS pos_visible,
                       s.display_order
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                LEFT JOIN product_schema.product_unit_conversions base
                  ON base.merchant_id = mpa.merchant_id
                 AND base.product_id = p.product_id AND base.is_base
                LEFT JOIN catalog_schema.store_product_selling_settings s
                  ON s.merchant_id = mpa.merchant_id AND s.store_id = ?
                 AND s.product_id = p.product_id
                WHERE p.product_id = ? AND p.initial_product = false
                  AND p.status = 'ACTIVE'
                  AND coalesce(s.selling_enabled, true)
                  AND coalesce(s.pos_visible, true)
                """.formatted(ProductUomQueryApiImpl.PRODUCT_COLUMNS),
                merchant, store, productId.trim());
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return buildStoreItems(merchant, store, rows).stream().findFirst();
    }

    /** Dựng item catalog Điểm từ các dòng Product đã lọc trước phân trang. */
    private List<StoreSellableItem> buildStoreItems(
            String merchant, String store, List<Map<String, Object>> rows) {
        List<String> productIds = rows.stream().map(r -> str(r, "product_id")).toList();
        Map<String, ProductSummaryView> summaries = uomQuery.enrichSummaries(merchant, rows);
        Map<String, List<ProductUomLine>> linesByProduct = new HashMap<>();
        uomLinesFor(merchant, productIds, linesByProduct);
        Map<String, EffectivePriceSummary> prices =
                pricingLookup.getEffectiveBatchPrices(merchant, store, productIds);
        // Giá đúng từng đơn vị của cả trang trong một lệnh gọi lô
        // PricingQueryApi (zero N+1 theo sản phẩm/đơn vị).
        List<PricingQueryApi.ProductUnitKey> priceKeys = new ArrayList<>();
        linesByProduct.forEach((pid, lines) -> lines.forEach(line ->
                priceKeys.add(new PricingQueryApi.ProductUnitKey(pid, line.uomCode()))));
        Map<PricingQueryApi.ProductUnitKey, PricingQueryApi.EffectivePriceView> unitPriceViews =
                priceKeys.isEmpty() ? Map.of()
                        : pricingQuery().resolveEffectivePrices(
                                merchant, store, priceKeys, null);

        List<StoreSellableItem> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String productId = str(row, "product_id");
            EffectivePriceSummary price = basePrice(prices, productId);
            BigDecimal effectivePrice = price == null ? null : price.effectivePrice();
            boolean priceConfigured = effectivePrice != null;
            List<ProductUomLine> lines =
                    List.copyOf(linesByProduct.getOrDefault(productId, List.of()));
            List<UnitPriceView> unitPrices = lines.stream().map(line -> {
                var view = unitPriceViews.get(new PricingQueryApi.ProductUnitKey(
                        productId, line.uomCode()));
                boolean configured = view != null && view.configured();
                return new UnitPriceView(line.uomCode(), configured,
                        configured ? null : PRICE_NOT_CONFIGURED,
                        configured ? view.price() : null,
                        view != null ? view.currency() : null,
                        view != null && view.appliedTier() != null
                                ? view.appliedTier().name() : null);
            }).toList();
            String baseUomCode = summaries.get(productId) != null
                    ? summaries.get(productId).baseUomCode() : null;
            var baseView = baseUomCode == null ? null
                    : unitPriceViews.get(new PricingQueryApi.ProductUnitKey(
                            productId, baseUomCode));
            if (!priceConfigured && baseView != null && baseView.configured()) {
                // SPI không trả giá nhưng PricingQueryApi đã cấu hình
                // (kể cả giá 0): không báo PRICE_NOT_CONFIGURED sai.
                priceConfigured = true;
                effectivePrice = baseView.price();
            }
            items.add(new StoreSellableItem(
                    summaries.get(productId),
                    lines,
                    bool(row, "selling_enabled", true),
                    bool(row, "pos_visible", true),
                    intVal(row, "display_order"),
                    true,
                    priceConfigured,
                    priceConfigured ? PRICE_CONFIGURED : PRICE_NOT_CONFIGURED,
                    priceConfigured ? effectivePrice : null,
                    price != null ? price.currencyCode()
                            : baseView != null ? baseView.currency() : null,
                    baseView != null && baseView.appliedTier() != null
                            ? baseView.appliedTier().name() : null,
                    priceConfigured ? null : PRICE_NOT_CONFIGURED,
                    unitPrices));
        }
        return List.copyOf(items);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, StoreSellableSetting> findStoreSellableSettings(
            String merchantId, String storeId, Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()
                || storeId == null || storeId.isBlank()) {
            return Map.of();
        }
        String merchant = uomQuery.requireMerchantId(merchantId);
        List<String> ids = productIds.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<String, StoreSellableSetting> result = new HashMap<>();
        for (String id : ids) {
            result.put(id, new StoreSellableSetting(id, true, true, null));
        }
        List<Object> params = new ArrayList<>();
        params.add(merchant);
        params.add(storeId.trim());
        params.addAll(ids);
        String sql = """
                SELECT product_id, selling_enabled, pos_visible, display_order
                FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ?
                  AND product_id IN (%s)
                """.formatted(placeholders(ids.size()));
        for (Map<String, Object> row : jdbc.queryForList(sql, params.toArray())) {
            String productId = str(row, "product_id");
            result.put(productId, new StoreSellableSetting(
                    productId,
                    bool(row, "selling_enabled", true),
                    bool(row, "pos_visible", true),
                    intVal(row, "display_order")));
        }
        return Map.copyOf(result);
    }

    @Override
    public Map<ProductUomKey, ProductUomView> validateProductUomForTransaction(
            String merchantId, Collection<ProductUomKey> keys) {
        return uomQuery.validateProductUomForTransaction(merchantId, keys);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<ProductUnitCandidate> pageProductUnitCandidates(
            ProductUnitCandidateQuery query) {
        if (query == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String merchant = uomQuery.requireMerchantId(query.merchantId());
        int page = Math.max(0, query.page());
        int size = Math.min(Math.max(1, query.size()), 500);
        String keyword = query.keyword() == null || query.keyword().isBlank()
                ? "" : query.keyword().trim().toLowerCase(Locale.ROOT);
        String categoryId = query.categoryId() == null || query.categoryId().isBlank()
                ? null : query.categoryId().trim();

        // Loc Category qua API module Category so huu (khong JOIN
        // category_schema): lay productIds cua Category roi loc trong
        // SQL product_schema cua module nay truoc phan trang.
        List<String> categoryProductIds = null;
        if (categoryId != null) {
            categoryProductIds = categoryAssignments.getByCategoryId(categoryId)
                    .stream().map(ProductCategoryDto::productId)
                    .filter(id -> id != null && !id.isBlank()).distinct().toList();
            if (categoryProductIds.isEmpty()) {
                return new PageResult<>(List.of(), 0L, page, size);
            }
        }

        // Nen bang gia Dot 4 Commit 2b: Product ACTIVE cua dung Chuoi
        // + dong quy doi ACTIVE, keyword literal position() tren
        // ten/SKU/ma don vi, loc truoc phan trang, COUNT cung dieu
        // kien. Gia (catalog_schema) khong JOIN o day: module Price
        // loc trang thai gia tren khoa tung chunk.
        StringBuilder fromWhere = new StringBuilder("""
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                JOIN product_schema.product_unit_conversions c
                  ON c.merchant_id = mpa.merchant_id
                 AND c.product_id = p.product_id AND c.status = 'ACTIVE'
                LEFT JOIN product_schema.units_of_measure u
                       ON u.code = upper(c.selling_unit_code)
                LEFT JOIN product_schema.merchant_units mu
                       ON mu.merchant_id = c.merchant_id
                      AND mu.code = upper(c.selling_unit_code)
                WHERE p.initial_product = false AND p.status = 'ACTIVE'
                  AND (cast(? as varchar) = ''
                       OR position(cast(? as varchar) in lower(p.name)) > 0
                       OR position(cast(? as varchar) in lower(coalesce(mpa.sku, ''))) > 0
                       OR position(cast(? as varchar) in
                                 lower(c.selling_unit_code)) > 0)
                """);
        List<Object> filterParams = new ArrayList<>(
                List.of(merchant, keyword, keyword, keyword, keyword));
        if (categoryProductIds != null) {
            fromWhere.append(" AND p.product_id IN (")
                    .append(placeholders(categoryProductIds.size())).append(") ");
            filterParams.addAll(categoryProductIds);
        }
        Long total = jdbc.queryForObject(
                "SELECT count(*) " + fromWhere, Long.class, filterParams.toArray());
        List<Object> pageParams = new ArrayList<>(filterParams);
        pageParams.add(size);
        pageParams.add(page * size);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.product_id, p.name, p.product_kind, p.status,
                       p.vat_classification_code, p.version,
                       mpa.merchant_id, mpa.sku, mpa.track_inventory,
                       upper(c.selling_unit_code) AS unit_code, c.is_base,
                       coalesce(u.display_name, mu.display_name) AS unit_name
                """ + fromWhere + """
                ORDER BY lower(p.name) ASC, lower(coalesce(mpa.sku, '')) ASC,
                         upper(c.selling_unit_code) ASC, p.product_id ASC
                LIMIT ? OFFSET ?
                """, pageParams.toArray());
        if (rows.isEmpty()) {
            return new PageResult<>(List.of(), total == null ? 0L : total, page, size);
        }
        // Category cua trang qua API module Category (batch, zero N+1).
        List<String> productIds = rows.stream()
                .map(r -> str(r, "product_id")).distinct().toList();
        Map<String, String> categoryIdByProduct = new HashMap<>();
        for (ProductCategoryDto dto : categoryAssignments.getByProductIds(productIds)) {
            categoryIdByProduct.putIfAbsent(dto.productId(), dto.categoryId());
        }
        Set<String> categoryIds = categoryIdByProduct.values().stream()
                .filter(id -> id != null && !id.isBlank()).collect(Collectors.toSet());
        Map<String, CategorySummaryView> categories = categoryIds.isEmpty()
                || !uomQuery.actorMerchantMatches(merchant)
                ? Map.of()
                : categoryQueryApi.findSummariesByIds(categoryIds);
        List<ProductUnitCandidate> content = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String productId = str(row, "product_id");
            String catId = categoryIdByProduct.get(productId);
            CategorySummaryView cat = catId == null ? null : categories.get(catId);
            content.add(new ProductUnitCandidate(
                    productId,
                    str(row, "merchant_id"),
                    str(row, "name"),
                    str(row, "sku"),
                    catId,
                    cat == null ? null : cat.name(),
                    str(row, "unit_code"),
                    str(row, "unit_name"),
                    bool(row, "is_base", false),
                    str(row, "status"),
                    str(row, "product_kind"),
                    bool(row, "track_inventory", false),
                    str(row, "vat_classification_code"),
                    longVal(row, "version")));
        }
        return new PageResult<>(List.copyOf(content),
                total == null ? 0L : total, page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDependencySummary countProductDependencies(String productId) {
        if (productId == null || productId.isBlank()) {
            return new ProductDependencySummary(productId, false, false, null,
                    0, 0, 0, 0, 0, false, false);
        }
        String id = productId.trim();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.initial_product, mpa.merchant_id,
                       (SELECT count(*) FROM product_schema.merchant_product_assignment a
                        WHERE a.source_product_id = p.product_id) AS adoption_count,
                       (SELECT count(*) FROM product_schema.product_unit_conversions c
                        WHERE c.product_id = p.product_id) AS conversion_count,
                       (SELECT count(*) FROM catalog_schema.store_product_selling_settings s
                        WHERE s.product_id = p.product_id) AS store_setting_count
                FROM product_schema.products p
                LEFT JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id
                WHERE p.product_id = ?
                """, id);
        if (rows.isEmpty()) {
            return new ProductDependencySummary(id, false, false, null,
                    0, 0, 0, 0, 0, false, false);
        }
        Map<String, Object> row = rows.get(0);
        String merchantId = str(row, "merchant_id");
        long orderItemCount = merchantId == null ? 0L
                : orderTransactions.countOrderItemsForProduct(merchantId, id);
        long inventoryCount = merchantId == null ? 0L
                : inventoryTransactions.countInventoryDependencies(merchantId, id);
        long adoptionCount = longVal(row, "adoption_count");
        long conversionCount = longVal(row, "conversion_count");
        long storeSettingCount = longVal(row, "store_setting_count");
        boolean hasTransactions = orderItemCount > 0 || inventoryCount > 0;
        boolean inUse = adoptionCount > 0 || conversionCount > 0
                || storeSettingCount > 0 || hasTransactions;
        return new ProductDependencySummary(
                id, true, bool(row, "initial_product", false), merchantId,
                adoptionCount, conversionCount, storeSettingCount,
                orderItemCount, inventoryCount, hasTransactions, inUse);
    }
}
