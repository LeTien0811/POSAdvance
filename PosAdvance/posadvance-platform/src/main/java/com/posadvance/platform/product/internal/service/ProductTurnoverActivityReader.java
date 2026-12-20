package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.product.api.ProductTurnoverActivityApi;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProductTurnoverActivityReader implements ProductTurnoverActivityApi {
    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Map<String,String> findActivities(String merchantId, Collection<String> productIds) {
        if (merchantId == null || productIds == null || productIds.isEmpty()) return Map.of();
        return jdbc.query("""
                SELECT a.product_id, a.turnover_activity_code
                  FROM product_schema.merchant_product_assignment a
                  JOIN product_schema.products p ON p.product_id=a.product_id
                 WHERE a.merchant_id=:merchant AND a.product_id IN (:ids)
                   AND a.turnover_activity_code IS NOT NULL AND p.status='ACTIVE'
                   AND p.product_kind='GOODS'
                """, Map.of("merchant",merchantId,"ids",productIds),rs -> {
            Map<String,String> results = new HashMap<>();
            while (rs.next()) results.put(rs.getString(1),rs.getString(2));
            return Map.copyOf(results);
        });
    }
}
