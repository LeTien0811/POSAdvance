package com.posadvance.platform.product.internal.uom;

import com.posadvance.platform.product.api.UnitOfMeasureApi.ProductUnitConversionDto;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDependencySummary;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lưu trữ JDBC cho Danh mục Đơn vị tính chuẩn (SYSTEM), Quy đổi đơn vị bán theo Product
 * và Giá bán theo đơn vị quy cách.
 */
@Repository
@RequiredArgsConstructor
public class UnitOfMeasureStore {

    private final JdbcTemplate jdbc;

    private static final RowMapper<UnitDto> UNIT_MAPPER = (rs, rowNum) -> new UnitDto(
            rs.getString("code"),
            rs.getString("display_name"),
            rs.getString("symbol"),
            rs.getString("unit_group"),
            rs.getString("status"),
            rs.getInt("decimal_precision"),
            rs.getBoolean("allow_fractional"),
            rs.getString("standard_base_code"),
            rs.getBigDecimal("standard_factor"),
            rs.getLong("version"),
            toOffset(rs, "updated_at"));

    private static OffsetDateTime toOffset(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, OffsetDateTime.class);
    }

    public Optional<UnitDto> findUnit(String code) {
        List<UnitDto> rows = jdbc.query("""
                SELECT code, display_name, symbol, unit_group, status, decimal_precision, allow_fractional,
                       standard_base_code, standard_factor, version, updated_at
                FROM product_schema.units_of_measure
                WHERE code = ?
                """, UNIT_MAPPER, code);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Map<String, UnitDto> findUnitsByCodes(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Map.of();
        }
        List<String> distinct = codes.stream().filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toUpperCase()).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(distinct.size(), "?"));
        List<UnitDto> rows = jdbc.query("""
                SELECT code, display_name, symbol, unit_group, status, decimal_precision, allow_fractional,
                       standard_base_code, standard_factor, version, updated_at
                FROM product_schema.units_of_measure
                WHERE code IN (%s)
                """.formatted(placeholders), UNIT_MAPPER, distinct.toArray());
        Map<String, UnitDto> map = new HashMap<>();
        for (UnitDto u : rows) {
            map.put(u.code(), u);
        }
        return map;
    }

    public List<UnitDto> searchUnits(String keyword, String unitGroup, String status, int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT code, display_name, symbol, unit_group, status, decimal_precision, allow_fractional,
                       standard_base_code, standard_factor, version, updated_at
                FROM product_schema.units_of_measure
                WHERE 1=1
                """);
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase().replace("\\", "\\\\")
                    .replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" AND (lower(code) LIKE ? ESCAPE '\\' OR lower(display_name) LIKE ? ESCAPE '\\' OR lower(symbol) LIKE ? ESCAPE '\\')");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (unitGroup != null && !unitGroup.isBlank()) {
            sql.append(" AND unit_group = ?");
            params.add(unitGroup.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = ?");
            params.add(status.trim().toUpperCase());
        }
        sql.append(" ORDER BY unit_group ASC, code ASC LIMIT ? OFFSET ?");
        params.add(limit);
        params.add(offset);
        return jdbc.query(sql.toString(), UNIT_MAPPER, params.toArray());
    }

    public long countUnits(String keyword, String unitGroup, String status) {
        StringBuilder sql = new StringBuilder("SELECT count(*) FROM product_schema.units_of_measure WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase().replace("\\", "\\\\")
                    .replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" AND (lower(code) LIKE ? ESCAPE '\\' OR lower(display_name) LIKE ? ESCAPE '\\' OR lower(symbol) LIKE ? ESCAPE '\\')");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (unitGroup != null && !unitGroup.isBlank()) {
            sql.append(" AND unit_group = ?");
            params.add(unitGroup.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = ?");
            params.add(status.trim().toUpperCase());
        }
        Long total = jdbc.queryForObject(sql.toString(), Long.class, params.toArray());
        return total == null ? 0L : total;
    }

    public void insertUnit(String code, String displayName, String symbol, String unitGroup,
            int decimalPrecision, boolean allowFractional, String standardBaseCode, BigDecimal standardFactor,
            String actorSubject) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("""
                INSERT INTO product_schema.units_of_measure
                    (code, display_name, symbol, unit_group, status, decimal_precision, allow_fractional,
                     standard_base_code, standard_factor, version, created_by, updated_by, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?, 0, ?, ?, ?, ?)
                """, code, displayName, symbol, unitGroup, decimalPrecision, allowFractional,
                standardBaseCode, standardFactor, actorSubject, actorSubject, now, now);
    }

    public int updateUnit(String code, long expectedVersion, String displayName, String symbol,
            String unitGroup, int decimalPrecision, boolean allowFractional,
            String standardBaseCode, BigDecimal standardFactor, String actorSubject) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return jdbc.update("""
                UPDATE product_schema.units_of_measure
                SET display_name = ?, symbol = ?, unit_group = ?, decimal_precision = ?, allow_fractional = ?,
                    standard_base_code = ?, standard_factor = ?, version = version + 1,
                    updated_by = ?, updated_at = ?
                WHERE code = ? AND version = ?
                """, displayName, symbol, unitGroup, decimalPrecision, allowFractional,
                standardBaseCode, standardFactor, actorSubject, now, code, expectedVersion);
    }

    public int updateUnitStatus(String code, long expectedVersion, String status, String actorSubject) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return jdbc.update("""
                UPDATE product_schema.units_of_measure
                SET status = ?, version = version + 1, updated_by = ?, updated_at = ?
                WHERE code = ? AND version = ?
                """, status, actorSubject, now, code, expectedVersion);
    }

    public UnitDependencySummary unitDependencies(String code) {
        long productBase = queryCount(
                "SELECT count(*) FROM product_schema.products WHERE upper(unit_code) = ?", code);
        long convCount = queryCount(
                "SELECT count(*) FROM product_schema.product_unit_conversions WHERE upper(selling_unit_code) = ? OR upper(base_unit_code) = ?",
                code, code);
        long orderCount = queryCount(
                "SELECT count(*) FROM order_schema.order_items WHERE upper(base_unit) = ? OR upper(COALESCE(selling_unit, '')) = ?",
                code, code);
        return new UnitDependencySummary(code, productBase, convCount, orderCount,
                (productBase + convCount + orderCount) > 0);
    }

    // --- Product Unit Conversions ---

    public List<ProductUnitConversionDto> listConversions(String merchantId, String productId, boolean activeOnly) {
        String sql = """
                SELECT c.id, c.merchant_id, c.product_id, c.selling_unit_code,
                       u.display_name, u.symbol, u.unit_group, u.decimal_precision, u.allow_fractional,
                       c.base_unit_code, c.conversion_factor, c.conversion_source, c.status, c.version, c.updated_at,
                       EXISTS (SELECT 1 FROM order_schema.order_items oi WHERE oi.unit_conversion_id = c.id) AS ref_orders
                FROM product_schema.product_unit_conversions c
                JOIN product_schema.units_of_measure u ON u.code = c.selling_unit_code
                WHERE c.merchant_id = ? AND c.product_id = ?
                """ + (activeOnly ? " AND c.status = 'ACTIVE' " : "") + """
                ORDER BY c.conversion_factor ASC, c.selling_unit_code ASC
                """;
        return jdbc.query(sql, (rs, rowNum) -> mapConversion(rs), merchantId, productId);
    }

    public Map<String, List<ProductUnitConversionDto>> listActiveConversionsBatch(
            String merchantId, Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<String> ids = productIds.stream().distinct().toList();
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        params.addAll(ids);
        String sql = """
                SELECT c.id, c.merchant_id, c.product_id, c.selling_unit_code,
                       u.display_name, u.symbol, u.unit_group, u.decimal_precision, u.allow_fractional,
                       c.base_unit_code, c.conversion_factor, c.conversion_source, c.status, c.version, c.updated_at,
                       false AS ref_orders
                FROM product_schema.product_unit_conversions c
                JOIN product_schema.units_of_measure u ON u.code = c.selling_unit_code
                WHERE c.merchant_id = ? AND c.status = 'ACTIVE' AND c.product_id IN (%s)
                ORDER BY c.conversion_factor ASC, c.selling_unit_code ASC
                """.formatted(placeholders);
        List<ProductUnitConversionDto> rows = jdbc.query(sql, (rs, rowNum) -> mapConversion(rs), params.toArray());
        Map<String, List<ProductUnitConversionDto>> result = new HashMap<>();
        for (ProductUnitConversionDto row : rows) {
            result.computeIfAbsent(row.productId(), k -> new ArrayList<>()).add(row);
        }
        return result;
    }

    public Optional<ProductUnitConversionDto> findConversionById(String merchantId, String productId, UUID id) {
        List<ProductUnitConversionDto> rows = jdbc.query("""
                SELECT c.id, c.merchant_id, c.product_id, c.selling_unit_code,
                       u.display_name, u.symbol, u.unit_group, u.decimal_precision, u.allow_fractional,
                       c.base_unit_code, c.conversion_factor, c.conversion_source, c.status, c.version, c.updated_at,
                       EXISTS (SELECT 1 FROM order_schema.order_items oi WHERE oi.unit_conversion_id = c.id) AS ref_orders
                FROM product_schema.product_unit_conversions c
                JOIN product_schema.units_of_measure u ON u.code = c.selling_unit_code
                WHERE c.merchant_id = ? AND c.product_id = ? AND c.id = ?
                """, (rs, rowNum) -> mapConversion(rs), merchantId, productId, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<ProductUnitConversionDto> findActiveConversionBySellingUnit(
            String merchantId, String productId, String sellingUnitCode) {
        List<ProductUnitConversionDto> rows = jdbc.query("""
                SELECT c.id, c.merchant_id, c.product_id, c.selling_unit_code,
                       u.display_name, u.symbol, u.unit_group, u.decimal_precision, u.allow_fractional,
                       c.base_unit_code, c.conversion_factor, c.conversion_source, c.status, c.version, c.updated_at,
                       false AS ref_orders
                FROM product_schema.product_unit_conversions c
                JOIN product_schema.units_of_measure u ON u.code = c.selling_unit_code
                WHERE c.merchant_id = ? AND c.product_id = ? AND c.selling_unit_code = ? AND c.status = 'ACTIVE'
                """, (rs, rowNum) -> mapConversion(rs), merchantId, productId, sellingUnitCode);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public boolean existsConversion(String merchantId, String productId, String sellingUnitCode) {
        return queryCount("""
                SELECT count(*) FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND product_id = ? AND selling_unit_code = ?
                """, merchantId, productId, sellingUnitCode) > 0;
    }

    public UUID insertConversion(String merchantId, String productId, String sellingUnitCode, String baseUnitCode,
            BigDecimal factor, String source, String actorMembershipId) {
        UUID id = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("""
                INSERT INTO product_schema.product_unit_conversions
                    (id, merchant_id, product_id, selling_unit_code, base_unit_code,
                     conversion_factor, conversion_source, status, version, created_by, updated_by, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', 0, ?, ?, ?, ?)
                """, id, merchantId, productId, sellingUnitCode, baseUnitCode, factor, source,
                actorMembershipId, actorMembershipId, now, now);
        return id;
    }

    public int updateConversion(String merchantId, String productId, UUID id, long expectedVersion,
            BigDecimal factor, String status, String actorMembershipId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return jdbc.update("""
                UPDATE product_schema.product_unit_conversions
                SET conversion_factor = ?, status = ?, version = version + 1, updated_by = ?, updated_at = ?
                WHERE id = ? AND merchant_id = ? AND product_id = ? AND version = ?
                """, factor, status, actorMembershipId, now, id, merchantId, productId, expectedVersion);
    }

    // --- Explicit Selling Unit Prices (minimal CP-02 contract) ---

    public record ExplicitSellingUnitPrice(BigDecimal salePrice, String currencyCode, String storeId) {
    }

    public Optional<ExplicitSellingUnitPrice> findEffectiveSellingUnitPrice(
            String merchantId, String storeId, String productId, String sellingUnitCode) {
        List<ExplicitSellingUnitPrice> rows = jdbc.query("""
                SELECT sale_price, currency_code, store_id
                FROM catalog_schema.product_selling_unit_prices
                WHERE merchant_id = ? AND product_id = ? AND selling_unit_code = ? AND status = 'ACTIVE'
                  AND (store_id IS NULL OR store_id = ?)
                ORDER BY CASE WHEN store_id = ? THEN 0 ELSE 1 END
                LIMIT 1
                """, (rs, rowNum) -> new ExplicitSellingUnitPrice(
                rs.getBigDecimal("sale_price"),
                rs.getString("currency_code"),
                rs.getString("store_id")),
                merchantId, productId, sellingUnitCode, storeId == null ? "" : storeId, storeId == null ? "" : storeId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Map<String, ExplicitSellingUnitPrice> findEffectiveSellingUnitPricesBatch(
            String merchantId, String storeId, Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<String> ids = productIds.stream().distinct().toList();
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        params.add(storeId == null ? "" : storeId);
        params.addAll(ids);
        String sql = """
                SELECT product_id, selling_unit_code, sale_price, currency_code, store_id
                FROM catalog_schema.product_selling_unit_prices
                WHERE merchant_id = ? AND status = 'ACTIVE'
                  AND (store_id IS NULL OR store_id = ?)
                  AND product_id IN (%s)
                """.formatted(placeholders);
        Map<String, ExplicitSellingUnitPrice> map = new HashMap<>();
        jdbc.query(sql, rs -> {
            String key = rs.getString("product_id") + "::" + rs.getString("selling_unit_code");
            String rowStore = rs.getString("store_id");
            ExplicitSellingUnitPrice next = new ExplicitSellingUnitPrice(
                    rs.getBigDecimal("sale_price"), rs.getString("currency_code"), rowStore);
            ExplicitSellingUnitPrice existing = map.get(key);
            // Ưu tiên Store override hơn Merchant base.
            if (existing == null || (rowStore != null && existing.storeId() == null)) {
                map.put(key, next);
            }
        }, params.toArray());
        return map;
    }

    public void upsertSellingUnitPrice(String merchantId, String storeId, String productId,
            String sellingUnitCode, BigDecimal salePrice, String currencyCode, String actorMembershipId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        int updated = jdbc.update("""
                UPDATE catalog_schema.product_selling_unit_prices
                SET sale_price = ?, currency_code = ?, status = 'ACTIVE', updated_by = ?, updated_at = ?
                WHERE merchant_id = ? AND COALESCE(store_id, '') = ? AND product_id = ? AND selling_unit_code = ?
                """, salePrice, currencyCode, actorMembershipId, now,
                merchantId, storeId == null ? "" : storeId, productId, sellingUnitCode);
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO catalog_schema.product_selling_unit_prices
                        (id, merchant_id, store_id, product_id, selling_unit_code, sale_price, currency_code, status, updated_by, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)
                    """, UUID.randomUUID(), merchantId, storeId, productId, sellingUnitCode,
                    salePrice, currencyCode, actorMembershipId, now);
        }
    }

    // --- Legacy Unmapped Units & Product Dependency Checks ---

    public record LegacyUnmappedProductUnit(String productId, String name, String sku, String unitCode, String status) {
    }

    public List<LegacyUnmappedProductUnit> findLegacyUnmappedProducts(String merchantId) {
        return jdbc.query("""
                SELECT p.product_id, p.name, p.sku, p.unit_code, p.status
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                LEFT JOIN product_schema.units_of_measure u ON u.code = upper(p.unit_code)
                WHERE u.code IS NULL
                ORDER BY p.name ASC
                """, (rs, rowNum) -> new LegacyUnmappedProductUnit(
                rs.getString("product_id"),
                rs.getString("name"),
                rs.getString("sku"),
                rs.getString("unit_code"),
                rs.getString("status")), merchantId);
    }

    public record ProductDependencyCounts(long orderCount, long inventoryCount, long serviceTaskCount) {
        public boolean hasAny() {
            return orderCount > 0 || inventoryCount > 0 || serviceTaskCount > 0;
        }
    }

    public ProductDependencyCounts productDependencies(String merchantId, String productId) {
        long orders = queryCount("""
                SELECT count(*) FROM order_schema.order_items oi
                JOIN order_schema.orders o ON o.id = oi.order_id
                WHERE o.merchant_id = ? AND oi.merchant_product_id = ?
                """, merchantId, productId);
        long invBalances = queryCount("""
                SELECT count(*) FROM catalog_schema.inventory_balances
                WHERE merchant_id = ? AND merchant_product_id = ? AND on_hand_qty <> 0
                """, merchantId, productId);
        long invMovements = queryCount("""
                SELECT count(*) FROM catalog_schema.inventory_movements
                WHERE merchant_id = ? AND merchant_product_id = ?
                """, merchantId, productId);
        long serviceTasks = queryCount("""
                SELECT count(*) FROM order_schema.service_tasks st
                JOIN order_schema.order_items oi ON oi.order_id = st.order_id
                WHERE st.merchant_id = ? AND oi.merchant_product_id = ?
                """, merchantId, productId);
        return new ProductDependencyCounts(orders, invBalances + invMovements, serviceTasks);
    }

    private ProductUnitConversionDto mapConversion(ResultSet rs) throws SQLException {
        return new ProductUnitConversionDto(
                rs.getObject("id", UUID.class),
                rs.getString("merchant_id"),
                rs.getString("product_id"),
                rs.getString("selling_unit_code"),
                rs.getString("display_name"),
                rs.getString("symbol"),
                rs.getString("unit_group"),
                rs.getInt("decimal_precision"),
                rs.getBoolean("allow_fractional"),
                rs.getString("base_unit_code"),
                rs.getBigDecimal("conversion_factor"),
                rs.getString("conversion_source"),
                rs.getString("status"),
                rs.getLong("version"),
                rs.getBoolean("ref_orders"),
                toOffset(rs, "updated_at"));
    }

    private long queryCount(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }
}
