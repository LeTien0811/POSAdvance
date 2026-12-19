package com.posadvance.platform.product.internal.uom;

import com.posadvance.platform.inventory.api.InventoryTransactionQueryApi;
import com.posadvance.platform.order.api.OrderTransactionQueryApi;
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
    // Dot 3B Commit 2a: giao dich order/inventory qua Java Query API
    // cua module so huu, khong query cheo order_schema/catalog_schema
    // tu product nua (tru store setting/price tuong minh von thuoc
    // catalog product).
    private final OrderTransactionQueryApi orderTransactions;
    private final InventoryTransactionQueryApi inventoryTransactions;

    private static final String SYSTEM_COLUMNS = """
            code, display_name, symbol, unit_group, status, decimal_precision, allow_fractional,
            standard_base_code, standard_factor, version, updated_at, description,
            'SYSTEM' AS source
            """;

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
            toOffset(rs, "updated_at"),
            rs.getString("source"),
            rs.getString("description"),
            false);

    private static final RowMapper<UnitDto> MERCHANT_UNIT_MAPPER = (rs, rowNum) -> new UnitDto(
            rs.getString("code"),
            rs.getString("display_name"),
            rs.getString("symbol"),
            rs.getString("unit_group"),
            rs.getString("status"),
            rs.getInt("decimal_precision"),
            rs.getBoolean("allow_fractional"),
            null,
            null,
            rs.getLong("version"),
            toOffset(rs, "updated_at"),
            "MERCHANT",
            rs.getString("description"),
            false);

    private static OffsetDateTime toOffset(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, OffsetDateTime.class);
    }

    public Optional<UnitDto> findUnit(String code) {
        List<UnitDto> rows = jdbc.query("""
                SELECT %s
                FROM product_schema.units_of_measure
                WHERE code = ?
                """.formatted(SYSTEM_COLUMNS), UNIT_MAPPER, code);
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
                SELECT %s
                FROM product_schema.units_of_measure
                WHERE code IN (%s)
                """.formatted(SYSTEM_COLUMNS, placeholders), UNIT_MAPPER, distinct.toArray());
        Map<String, UnitDto> map = new HashMap<>();
        for (UnitDto u : rows) {
            map.put(u.code(), u);
        }
        return map;
    }

    public List<UnitDto> searchUnits(String keyword, String unitGroup, String status, int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT %s
                FROM product_schema.units_of_measure
                WHERE 1=1
                """.formatted(SYSTEM_COLUMNS));
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            // Tim kiem literal: locate tranh ky tu dai dien %/_ cua LIKE.
            String needle = keyword.trim().toLowerCase();
            sql.append(" AND (locate(lower(?), lower(code)) > 0"
                    + " OR locate(lower(?), lower(display_name)) > 0"
                    + " OR locate(lower(?), lower(symbol)) > 0"
                    + " OR locate(lower(?), lower(coalesce(description, ''))) > 0)");
            params.add(needle);
            params.add(needle);
            params.add(needle);
            params.add(needle);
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
            // Tim kiem literal: locate tranh ky tu dai dien %/_ cua LIKE.
            String needle = keyword.trim().toLowerCase();
            sql.append(" AND (locate(lower(?), lower(code)) > 0"
                    + " OR locate(lower(?), lower(display_name)) > 0"
                    + " OR locate(lower(?), lower(symbol)) > 0"
                    + " OR locate(lower(?), lower(coalesce(description, ''))) > 0)");
            params.add(needle);
            params.add(needle);
            params.add(needle);
            params.add(needle);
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
            String description, String actorSubject) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("""
                INSERT INTO product_schema.units_of_measure
                    (code, display_name, symbol, unit_group, status, decimal_precision, allow_fractional,
                     standard_base_code, standard_factor, description, version, created_by, updated_by, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?, ?, 0, ?, ?, ?, ?)
                """, code, displayName, symbol, unitGroup, decimalPrecision, allowFractional,
                standardBaseCode, standardFactor, description, actorSubject, actorSubject, now, now);
    }

    public int updateUnit(String code, long expectedVersion, String displayName, String symbol,
            String unitGroup, int decimalPrecision, boolean allowFractional,
            String standardBaseCode, BigDecimal standardFactor, String description, String actorSubject) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return jdbc.update("""
                UPDATE product_schema.units_of_measure
                SET display_name = ?, symbol = ?, unit_group = ?, decimal_precision = ?, allow_fractional = ?,
                    standard_base_code = ?, standard_factor = ?, description = ?, version = version + 1,
                    updated_by = ?, updated_at = ?
                WHERE code = ? AND version = ?
                """, displayName, symbol, unitGroup, decimalPrecision, allowFractional,
                standardBaseCode, standardFactor, description, actorSubject, now, code, expectedVersion);
    }

    public int updateUnitStatus(String code, long expectedVersion, String status, String actorSubject) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return jdbc.update("""
                UPDATE product_schema.units_of_measure
                SET status = ?, version = version + 1, updated_by = ?, updated_at = ?
                WHERE code = ? AND version = ?
                """, status, actorSubject, now, code, expectedVersion);
    }

    /**
     * Phu thuoc don vi SYSTEM (Dot 3B Commit 2a, muc 5.2): dem toan bo
     * Product ACTIVE gom mau initial_product=true va san pham Merchant
     * theo base_uom_code, cong dong quy doi ACTIVE lien quan; dong don
     * hang qua OrderTransactionQueryApi (chi so tong hop).
     */
    public UnitDependencySummary unitDependencies(String code) {
        long productBase = queryCount(
                "SELECT count(*) FROM product_schema.products WHERE status = 'ACTIVE' AND upper(base_uom_code) = ?", code);
        long convCount = queryCount(
                "SELECT count(*) FROM product_schema.product_unit_conversions WHERE status = 'ACTIVE' AND (upper(selling_unit_code) = ? OR upper(base_unit_code) = ?)",
                code, code);
        long orderCount = orderTransactions.countOrderItemsByUnitCode(null, code);
        return new UnitDependencySummary(code, productBase, convCount, orderCount,
                (productBase + convCount + orderCount) > 0);
    }


    // --- Merchant Units (Dot 3A, lop rieng cua Chuoi Kinh Doanh) ---

    private static final String MERCHANT_COLUMNS = """
            code, display_name, symbol, unit_group, status, decimal_precision,
            allow_fractional, version, updated_at, description
            """;

    public Optional<UnitDto> findMerchantUnit(String merchantId, String code) {
        List<UnitDto> rows = jdbc.query("""
                SELECT %s
                FROM product_schema.merchant_units
                WHERE merchant_id = ? AND code = ?
                """.formatted(MERCHANT_COLUMNS), MERCHANT_UNIT_MAPPER, merchantId, code);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /** Ma SYSTEM da ton tai (khong phan biet hoa/thuong) de chan namespace. */
    public boolean existsSystemCode(String code) {
        return queryCount(
                "SELECT count(*) FROM product_schema.units_of_measure WHERE lower(code) = lower(?)",
                code) > 0;
    }

    public Map<String, UnitDto> findMerchantUnitsByCodes(String merchantId,
            Collection<String> codes) {
        if (merchantId == null || merchantId.isBlank() || codes == null || codes.isEmpty()) {
            return Map.of();
        }
        List<String> distinct = codes.stream().filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toUpperCase()).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(distinct.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        params.addAll(distinct);
        List<UnitDto> rows = jdbc.query("""
                SELECT %s
                FROM product_schema.merchant_units
                WHERE merchant_id = ? AND code IN (%s)
                """.formatted(MERCHANT_COLUMNS, placeholders),
                MERCHANT_UNIT_MAPPER, params.toArray());
        Map<String, UnitDto> map = new HashMap<>();
        for (UnitDto u : rows) {
            map.put(u.code(), u);
        }
        return map;
    }

    public List<UnitDto> searchMerchantUnits(String merchantId, String keyword,
            String unitGroup, String status, int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT %s
                FROM product_schema.merchant_units
                WHERE merchant_id = ?
                """.formatted(MERCHANT_COLUMNS));
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        appendUnitFilters(sql, params, keyword, unitGroup, status);
        sql.append(" ORDER BY display_name ASC, code ASC LIMIT ? OFFSET ?");
        params.add(limit);
        params.add(offset);
        return jdbc.query(sql.toString(), MERCHANT_UNIT_MAPPER, params.toArray());
    }

    public long countMerchantUnits(String merchantId, String keyword,
            String unitGroup, String status) {
        StringBuilder sql = new StringBuilder(
                "SELECT count(*) FROM product_schema.merchant_units WHERE merchant_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        appendUnitFilters(sql, params, keyword, unitGroup, status);
        Long total = jdbc.queryForObject(sql.toString(), Long.class, params.toArray());
        return total == null ? 0L : total;
    }

    private void appendUnitFilters(StringBuilder sql, List<Object> params,
            String keyword, String unitGroup, String status) {
        if (keyword != null && !keyword.isBlank()) {
            String needle = keyword.trim().toLowerCase();
            sql.append(" AND (locate(lower(?), lower(code)) > 0"
                    + " OR locate(lower(?), lower(display_name)) > 0"
                    + " OR locate(lower(?), lower(symbol)) > 0"
                    + " OR locate(lower(?), lower(coalesce(description, ''))) > 0)");
            params.add(needle);
            params.add(needle);
            params.add(needle);
            params.add(needle);
        }
        if (unitGroup != null && !unitGroup.isBlank()) {
            sql.append(" AND unit_group = ?");
            params.add(unitGroup.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = ?");
            params.add(status.trim().toUpperCase());
        }
    }

    public void insertMerchantUnit(String id, String merchantId, String code,
            String displayName, String symbol, String unitGroup, int decimalPrecision,
            boolean allowFractional, String description, String actorMembershipId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("""
                INSERT INTO product_schema.merchant_units
                    (id, merchant_id, code, display_name, symbol, description, unit_group,
                     allow_fractional, decimal_precision, status, version,
                     created_by, updated_by, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', 0, ?, ?, ?, ?)
                """, id, merchantId, code, displayName, symbol, description, unitGroup,
                allowFractional, decimalPrecision, actorMembershipId, actorMembershipId,
                now, now);
    }

    public int updateMerchantUnit(String merchantId, String code, long expectedVersion,
            String displayName, String symbol, String unitGroup, int decimalPrecision,
            boolean allowFractional, String description, String actorMembershipId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return jdbc.update("""
                UPDATE product_schema.merchant_units
                SET display_name = ?, symbol = ?, unit_group = ?, decimal_precision = ?,
                    allow_fractional = ?, description = ?, version = version + 1,
                    updated_by = ?, updated_at = ?
                WHERE merchant_id = ? AND code = ? AND version = ?
                """, displayName, symbol, unitGroup, decimalPrecision, allowFractional,
                description, actorMembershipId, now, merchantId, code, expectedVersion);
    }

    public int updateMerchantUnitStatus(String merchantId, String code,
            long expectedVersion, String status, String actorMembershipId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return jdbc.update("""
                UPDATE product_schema.merchant_units
                SET status = ?, version = version + 1, updated_by = ?, updated_at = ?
                WHERE merchant_id = ? AND code = ? AND version = ?
                """, status, actorMembershipId, now, merchantId, code, expectedVersion);
    }

    public List<UnitDto> findActiveSystemUnits(int limit) {
        return jdbc.query("""
                SELECT %s
                FROM product_schema.units_of_measure
                WHERE status = 'ACTIVE'
                ORDER BY display_name ASC, code ASC LIMIT ?
                """.formatted(SYSTEM_COLUMNS), UNIT_MAPPER, limit);
    }

    public List<UnitDto> findActiveMerchantUnits(String merchantId, int limit) {
        return jdbc.query("""
                SELECT %s
                FROM product_schema.merchant_units
                WHERE merchant_id = ? AND status = 'ACTIVE'
                ORDER BY display_name ASC, code ASC LIMIT ?
                """.formatted(MERCHANT_COLUMNS), MERCHANT_UNIT_MAPPER, merchantId, limit);
    }

    /** Khoa FOR SHARE dong SYSTEM trong transaction cua caller. */
    public Optional<UnitDto> lockSystemUnitForShare(String code) {
        List<UnitDto> rows = jdbc.query("""
                SELECT %s
                FROM product_schema.units_of_measure
                WHERE code = ?
                FOR SHARE
                """.formatted(SYSTEM_COLUMNS), UNIT_MAPPER, code);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /** Khoa FOR SHARE dong merchant_units dung Merchant trong transaction caller. */
    public Optional<UnitDto> lockMerchantUnitForShare(String merchantId, String code) {
        List<UnitDto> rows = jdbc.query("""
                SELECT %s
                FROM product_schema.merchant_units
                WHERE merchant_id = ? AND code = ?
                FOR SHARE
                """.formatted(MERCHANT_COLUMNS), MERCHANT_UNIT_MAPPER, merchantId, code);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /**
     * Phu thuoc don vi rieng loc dung Merchant (Dot 3B Commit 2a):
     * Product ACTIVE co so qua assignment + dong quy doi ACTIVE cua
     * Merchant + dong don hang cua dung Merchant qua
     * OrderTransactionQueryApi (dong gioi han orderItemCount=0 cua
     * Dot 3A; cung ma rieng o Merchant khac khong chan cheo).
     */
    public UnitDependencySummary merchantUnitDependencies(String merchantId, String code) {
        long productBase = queryCount("""
                SELECT count(*) FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                WHERE p.status = 'ACTIVE' AND upper(p.base_uom_code) = ?
                """, merchantId, code);
        long convCount = queryCount("""
                SELECT count(*) FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND status = 'ACTIVE'
                  AND (upper(selling_unit_code) = ? OR upper(base_unit_code) = ?)
                """, merchantId, code, code);
        long orderCount = orderTransactions.countOrderItemsByUnitCode(merchantId, code);
        return new UnitDependencySummary(code, productBase, convCount, orderCount,
                (productBase + convCount + orderCount) > 0);
    }

    /** Ma SYSTEM dang co phu thuoc (mot query cho ca trang, tranh N+1). */
    public java.util.Set<String> lockedSystemCodes(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return java.util.Set.of();
        }
        List<String> distinct = codes.stream().filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toUpperCase()).distinct().toList();
        if (distinct.isEmpty()) {
            return java.util.Set.of();
        }
        String placeholders = String.join(",", Collections.nCopies(distinct.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.addAll(distinct);
        params.addAll(distinct);
        List<String> rows = jdbc.queryForList("""
                SELECT DISTINCT upper(base_uom_code) FROM product_schema.products
                WHERE status = 'ACTIVE' AND upper(base_uom_code) IN (%s)
                UNION
                SELECT DISTINCT upper(selling_unit_code)
                FROM product_schema.product_unit_conversions
                WHERE status = 'ACTIVE' AND upper(selling_unit_code) IN (%s)
                UNION
                SELECT DISTINCT upper(base_unit_code)
                FROM product_schema.product_unit_conversions
                WHERE status = 'ACTIVE' AND upper(base_unit_code) IN (%s)
                """.formatted(placeholders, placeholders, placeholders),
                String.class, mergeParams(params, distinct));
        return new java.util.HashSet<>(rows);
    }

    private Object[] mergeParams(List<Object> firstTwo, List<String> third) {
        List<Object> all = new ArrayList<>(firstTwo);
        all.addAll(third);
        return all.toArray();
    }

    /** Ma rieng dang co phu thuoc trong dung Merchant (mot query/trang). */
    public java.util.Set<String> lockedMerchantCodes(String merchantId,
            Collection<String> codes) {
        if (merchantId == null || codes == null || codes.isEmpty()) {
            return java.util.Set.of();
        }
        List<String> distinct = codes.stream().filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toUpperCase()).distinct().toList();
        if (distinct.isEmpty()) {
            return java.util.Set.of();
        }
        String placeholders = String.join(",", Collections.nCopies(distinct.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        params.addAll(distinct);
        params.add(merchantId);
        params.addAll(distinct);
        params.add(merchantId);
        params.addAll(distinct);
        List<String> rows = jdbc.queryForList("""
                SELECT DISTINCT upper(p.base_uom_code) FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                WHERE p.status = 'ACTIVE' AND upper(p.base_uom_code) IN (%s)
                UNION
                SELECT DISTINCT upper(selling_unit_code)
                FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND status = 'ACTIVE'
                  AND upper(selling_unit_code) IN (%s)
                UNION
                SELECT DISTINCT upper(base_unit_code)
                FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND status = 'ACTIVE'
                  AND upper(base_unit_code) IN (%s)
                """.formatted(placeholders, placeholders, placeholders),
                String.class, params.toArray());
        return new java.util.HashSet<>(rows);
    }

    /** Ghi uom_change_audit cung transaction voi mutation. */
    public void insertUomAudit(String actorMembershipId, String actorDomain,
            String contextType, String contextId, String merchantId, String action,
            String entityCode, String source, String reason,
            String beforeState, String afterState, String correlationId) {
        jdbc.update("""
                INSERT INTO product_schema.uom_change_audit
                    (audit_id, actor_membership_id, actor_domain, context_type, context_id,
                     merchant_id, action, entity_code, source, reason,
                     before_state, after_state, correlation_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?, now())
                """, UUID.randomUUID().toString(), actorMembershipId, actorDomain,
                contextType, contextId, merchantId, action, entityCode, source, reason,
                beforeState, afterState, correlationId);
    }

    // --- Product Unit Conversions ---

    public List<ProductUnitConversionDto> listConversions(String merchantId, String productId, boolean activeOnly) {
        String sql = """
                SELECT c.id, c.merchant_id, c.product_id, c.selling_unit_code,
                       coalesce(u.display_name, mu.display_name) AS display_name,
                       coalesce(u.symbol, mu.symbol) AS symbol,
                       coalesce(u.unit_group, mu.unit_group) AS unit_group,
                       coalesce(u.decimal_precision, mu.decimal_precision, 0) AS decimal_precision,
                       coalesce(u.allow_fractional, mu.allow_fractional, false) AS allow_fractional,
                       c.base_unit_code, c.conversion_factor, c.conversion_source, c.status, c.version, c.updated_at,
                       c.is_base, c.barcode, c.is_default_selling, c.is_default_purchasing,
                       false AS ref_orders
                FROM product_schema.product_unit_conversions c
                LEFT JOIN product_schema.units_of_measure u ON u.code = c.selling_unit_code
                LEFT JOIN product_schema.merchant_units mu
                       ON mu.merchant_id = c.merchant_id AND mu.code = c.selling_unit_code
                WHERE c.merchant_id = ? AND c.product_id = ?
                """ + (activeOnly ? " AND c.status = 'ACTIVE' " : "") + """
                ORDER BY c.conversion_factor ASC, c.selling_unit_code ASC
                """;
        return enrichReferencedByOrders(
                jdbc.query(sql, (rs, rowNum) -> mapConversion(rs), merchantId, productId));
    }

    /** referencedByOrders theo lo qua Order API (mot query, guard rong). */
    private List<ProductUnitConversionDto> enrichReferencedByOrders(
            List<ProductUnitConversionDto> rows) {
        if (rows.isEmpty()) {
            return rows;
        }
        java.util.Set<UUID> referenced = orderTransactions.findReferencedConversionIds(
                rows.stream().map(ProductUnitConversionDto::id).toList());
        if (referenced.isEmpty()) {
            return rows;
        }
        return rows.stream()
                .map(r -> referenced.contains(r.id()) ? r.withReferencedByOrders(true) : r)
                .toList();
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
                       coalesce(u.display_name, mu.display_name) AS display_name,
                       coalesce(u.symbol, mu.symbol) AS symbol,
                       coalesce(u.unit_group, mu.unit_group) AS unit_group,
                       coalesce(u.decimal_precision, mu.decimal_precision, 0) AS decimal_precision,
                       coalesce(u.allow_fractional, mu.allow_fractional, false) AS allow_fractional,
                       c.base_unit_code, c.conversion_factor, c.conversion_source, c.status, c.version, c.updated_at,
                       c.is_base, c.barcode, c.is_default_selling, c.is_default_purchasing,
                       false AS ref_orders
                FROM product_schema.product_unit_conversions c
                LEFT JOIN product_schema.units_of_measure u ON u.code = c.selling_unit_code
                LEFT JOIN product_schema.merchant_units mu
                       ON mu.merchant_id = c.merchant_id AND mu.code = c.selling_unit_code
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
                       coalesce(u.display_name, mu.display_name) AS display_name,
                       coalesce(u.symbol, mu.symbol) AS symbol,
                       coalesce(u.unit_group, mu.unit_group) AS unit_group,
                       coalesce(u.decimal_precision, mu.decimal_precision, 0) AS decimal_precision,
                       coalesce(u.allow_fractional, mu.allow_fractional, false) AS allow_fractional,
                       c.base_unit_code, c.conversion_factor, c.conversion_source, c.status, c.version, c.updated_at,
                       c.is_base, c.barcode, c.is_default_selling, c.is_default_purchasing,
                       false AS ref_orders
                FROM product_schema.product_unit_conversions c
                LEFT JOIN product_schema.units_of_measure u ON u.code = c.selling_unit_code
                LEFT JOIN product_schema.merchant_units mu
                       ON mu.merchant_id = c.merchant_id AND mu.code = c.selling_unit_code
                WHERE c.merchant_id = ? AND c.product_id = ? AND c.id = ?
                """, (rs, rowNum) -> mapConversion(rs), merchantId, productId, id);
        return enrichReferencedByOrders(rows).stream().findFirst();
    }

    public Optional<ProductUnitConversionDto> findActiveConversionBySellingUnit(
            String merchantId, String productId, String sellingUnitCode) {
        List<ProductUnitConversionDto> rows = jdbc.query("""
                SELECT c.id, c.merchant_id, c.product_id, c.selling_unit_code,
                       coalesce(u.display_name, mu.display_name) AS display_name,
                       coalesce(u.symbol, mu.symbol) AS symbol,
                       coalesce(u.unit_group, mu.unit_group) AS unit_group,
                       coalesce(u.decimal_precision, mu.decimal_precision, 0) AS decimal_precision,
                       coalesce(u.allow_fractional, mu.allow_fractional, false) AS allow_fractional,
                       c.base_unit_code, c.conversion_factor, c.conversion_source, c.status, c.version, c.updated_at,
                       c.is_base, c.barcode, c.is_default_selling, c.is_default_purchasing,
                       false AS ref_orders
                FROM product_schema.product_unit_conversions c
                LEFT JOIN product_schema.units_of_measure u ON u.code = c.selling_unit_code
                LEFT JOIN product_schema.merchant_units mu
                       ON mu.merchant_id = c.merchant_id AND mu.code = c.selling_unit_code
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


    // --- Dot 3B Commit 1: dong base + barcode tren dong quy doi ---

    /** Barcode cua dong base (null neu chua co dong base/barcode). */
    public String findBaseBarcode(String merchantId, String productId) {
        List<String> rows = jdbc.queryForList("""
                SELECT barcode FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND product_id = ? AND is_base
                """, String.class, merchantId, productId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** Barcode dong base theo lo product (guard rong, zero N+1). */
    public java.util.Map<String, String> findBaseBarcodes(
            String merchantId, Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return java.util.Map.of();
        }
        List<String> ids = productIds.stream().distinct().toList();
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        params.addAll(ids);
        java.util.Map<String, String> result = new HashMap<>();
        jdbc.query("""
                SELECT product_id, barcode FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND is_base AND product_id IN (%s)
                """.formatted(placeholders), rs -> {
            result.put(rs.getString("product_id"), rs.getString("barcode"));
        }, params.toArray());
        return result;
    }

    /** Barcode da dung tren dong ACTIVE cua Merchant (tru san pham dang sua). */
    public boolean existsActiveBarcode(String merchantId, String barcode,
            String excludeProductId) {
        if (barcode == null || barcode.isBlank()) {
            return false;
        }
        return queryCount("""
                SELECT count(*) FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND status = 'ACTIVE'
                  AND lower(barcode) = lower(?)
                  AND product_id <> ?
                """, merchantId, barcode.trim(),
                excludeProductId == null ? "" : excludeProductId) > 0;
    }

    /** Barcode ACTIVE trung tren dong khac (tru dung dong product+unit dang sua). */
    public boolean existsActiveBarcodeExcludingUnit(String merchantId, String barcode,
            String productId, String sellingUnitCode) {
        if (barcode == null || barcode.isBlank()) {
            return false;
        }
        return queryCount("""
                SELECT count(*) FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND status = 'ACTIVE'
                  AND lower(barcode) = lower(?)
                  AND NOT (product_id = ? AND upper(selling_unit_code) = upper(?))
                """, merchantId, barcode.trim(), productId,
                sellingUnitCode == null ? "" : sellingUnitCode) > 0;
    }

    /**
     * Sinh/chuan hoa dong base (factor 1, mac dinh ban/nhap neu san
     * pham chua co mac dinh ACTIVE) kem barcode; ON CONFLICT theo
     * unique hien huu (merchant_id, product_id, selling_unit_code).
     */
    public void upsertBaseConversion(String merchantId, String productId,
            String baseUnitCode, String barcode, String actorMembershipId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("""
                INSERT INTO product_schema.product_unit_conversions
                    (id, merchant_id, product_id, selling_unit_code, base_unit_code,
                     conversion_factor, conversion_source, status, version,
                     created_by, updated_by, created_at, updated_at,
                     is_base, barcode, is_default_selling, is_default_purchasing)
                VALUES (?, ?, ?, ?, ?, 1, 'MERCHANT_PACKAGING', 'ACTIVE', 0,
                        ?, ?, ?, ?, true, ?, false, false)
                ON CONFLICT (merchant_id, product_id, selling_unit_code) DO UPDATE
                SET is_base = true, base_unit_code = EXCLUDED.base_unit_code,
                    conversion_factor = 1, status = 'ACTIVE',
                    barcode = EXCLUDED.barcode,
                    updated_by = EXCLUDED.updated_by, updated_at = EXCLUDED.updated_at
                """, UUID.randomUUID(), merchantId, productId, baseUnitCode,
                baseUnitCode, actorMembershipId, actorMembershipId, now, now,
                barcode);
        jdbc.update("""
                UPDATE product_schema.product_unit_conversions c
                SET is_default_selling = true
                WHERE c.merchant_id = ? AND c.product_id = ? AND c.is_base
                  AND NOT EXISTS (SELECT 1 FROM product_schema.product_unit_conversions d
                                  WHERE d.product_id = c.product_id
                                    AND d.status = 'ACTIVE' AND d.is_default_selling)
                """, merchantId, productId);
        jdbc.update("""
                UPDATE product_schema.product_unit_conversions c
                SET is_default_purchasing = true
                WHERE c.merchant_id = ? AND c.product_id = ? AND c.is_base
                  AND NOT EXISTS (SELECT 1 FROM product_schema.product_unit_conversions d
                                  WHERE d.product_id = c.product_id
                                    AND d.status = 'ACTIVE' AND d.is_default_purchasing)
                """, merchantId, productId);
    }

    /** Cap nhat barcode dong base; tra so dong da sua (0 neu chua co dong base). */
    public int updateBaseBarcode(String merchantId, String productId, String barcode,
            String actorMembershipId) {
        return jdbc.update("""
                UPDATE product_schema.product_unit_conversions
                SET barcode = ?, version = version + 1, updated_by = ?, updated_at = now()
                WHERE merchant_id = ? AND product_id = ? AND is_base
                """, barcode, actorMembershipId, merchantId, productId);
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
                SELECT p.product_id, p.name, mpa.sku, p.base_uom_code, p.status
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                LEFT JOIN product_schema.units_of_measure u ON u.code = upper(p.base_uom_code)
                WHERE u.code IS NULL
                ORDER BY p.name ASC
                """, (rs, rowNum) -> new LegacyUnmappedProductUnit(
                rs.getString("product_id"),
                rs.getString("name"),
                rs.getString("sku"),
                rs.getString("base_uom_code"),
                rs.getString("status")), merchantId);
    }

    public record ProductDependencyCounts(long orderCount, long inventoryCount, long serviceTaskCount) {
        public boolean hasAny() {
            return orderCount > 0 || inventoryCount > 0 || serviceTaskCount > 0;
        }
    }

    /**
     * Phu thuoc giao dich cua Product qua EXISTS/COUNT API cua
     * order/inventory (Dot 3B Commit 2a), khong query cheo schema.
     */
    public ProductDependencyCounts productDependencies(String merchantId, String productId) {
        long orders = orderTransactions.countOrderItemsForProduct(merchantId, productId);
        long inventory = inventoryTransactions.countInventoryDependencies(merchantId, productId);
        long serviceTasks = orderTransactions.countServiceTasksForProduct(merchantId, productId);
        return new ProductDependencyCounts(orders, inventory, serviceTasks);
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
                toOffset(rs, "updated_at"),
                rs.getBoolean("is_base"),
                rs.getString("barcode"),
                rs.getBoolean("is_default_selling"),
                rs.getBoolean("is_default_purchasing"));
    }

    private long queryCount(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }
}
