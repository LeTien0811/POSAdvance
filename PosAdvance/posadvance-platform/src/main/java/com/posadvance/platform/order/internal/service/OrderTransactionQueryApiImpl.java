package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.order.api.OrderTransactionQueryApi;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * EXISTS/COUNT giao dịch bán hàng trên order_schema của chính module
 * order (index V5_144: order_items(merchant_product_id,
 * upper(selling_unit)), orders(merchant_id, id)). merchant_product_id
 * chứa product_id (khóa liên module giữ nguyên toàn Đợt 3B); phạm vi
 * Merchant xác minh qua orders.merchant_id, không tin id client khai.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderTransactionQueryApiImpl implements OrderTransactionQueryApi {

    private final JdbcTemplate jdbc;

    @Override
    public boolean hasAnyTransactionForProduct(String merchantId, String productId) {
        if (isBlank(merchantId) || isBlank(productId)) {
            return false;
        }
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM order_schema.order_items oi
                               JOIN order_schema.orders o ON o.id = oi.order_id
                               WHERE o.merchant_id = ?
                                 AND oi.merchant_product_id = ?)
                """, Boolean.class, merchantId.trim(), productId.trim());
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean hasAnyTransactionForProductUom(
            String merchantId, String productId, String uomCode) {
        if (isBlank(merchantId) || isBlank(productId) || isBlank(uomCode)) {
            return false;
        }
        // Dong moi khop dung selling_unit; dong lich su cu thieu
        // selling_unit fallback product-level (fail-closed: coi nhu
        // moi dong quy doi da phat sinh, khoa conversion_rate).
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM order_schema.order_items oi
                               JOIN order_schema.orders o ON o.id = oi.order_id
                               WHERE o.merchant_id = ?
                                 AND oi.merchant_product_id = ?
                                 AND (upper(coalesce(oi.selling_unit, '')) = upper(?)
                                      OR coalesce(trim(oi.selling_unit), '') = ''))
                """, Boolean.class,
                merchantId.trim(), productId.trim(), uomCode.trim());
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public long countOrderItemsForProduct(String merchantId, String productId) {
        if (isBlank(merchantId) || isBlank(productId)) {
            return 0L;
        }
        return count("""
                SELECT count(*) FROM order_schema.order_items oi
                JOIN order_schema.orders o ON o.id = oi.order_id
                WHERE o.merchant_id = ? AND oi.merchant_product_id = ?
                """, merchantId.trim(), productId.trim());
    }

    @Override
    public long countServiceTasksForProduct(String merchantId, String productId) {
        if (isBlank(merchantId) || isBlank(productId)) {
            return 0L;
        }
        return count("""
                SELECT count(*) FROM order_schema.service_tasks st
                JOIN order_schema.order_items oi ON oi.order_id = st.order_id
                WHERE st.merchant_id = ? AND oi.merchant_product_id = ?
                """, merchantId.trim(), productId.trim());
    }

    @Override
    public long countOrderItemsByUnitCode(String merchantId, String unitCode) {
        if (isBlank(unitCode)) {
            return 0L;
        }
        String code = unitCode.trim();
        if (isBlank(merchantId)) {
            // Don vi SYSTEM: tong hop toan he thong, khong lo tenant.
            return count("""
                    SELECT count(*) FROM order_schema.order_items
                    WHERE upper(base_unit) = upper(?)
                       OR upper(coalesce(selling_unit, '')) = upper(?)
                    """, code, code);
        }
        return count("""
                SELECT count(*) FROM order_schema.order_items oi
                JOIN order_schema.orders o ON o.id = oi.order_id
                WHERE o.merchant_id = ?
                  AND (upper(oi.base_unit) = upper(?)
                       OR upper(coalesce(oi.selling_unit, '')) = upper(?))
                """, merchantId.trim(), code, code);
    }

    @Override
    public Set<UUID> findReferencedConversionIds(Collection<UUID> conversionIds) {
        if (conversionIds == null || conversionIds.isEmpty()) {
            return Set.of();
        }
        List<UUID> ids = conversionIds.stream().filter(id -> id != null).distinct().toList();
        if (ids.isEmpty()) {
            return Set.of();
        }
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        return jdbc.queryForList("""
                SELECT DISTINCT unit_conversion_id FROM order_schema.order_items
                WHERE unit_conversion_id IN (%s)
                """.formatted(placeholders), UUID.class, ids.toArray())
                .stream().collect(Collectors.toUnmodifiableSet());
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
