package com.posadvance.platform.inventory.internal.reservation;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Truy vấn batch lượng giữ chỗ còn active, luôn lọc Merchant/Store/Product
 * trong cùng truy vấn (BUG-008). Reservation quá {@code expiresAt} tường
 * minh (V5_150, 6A-2) không còn tính vào available ngay cả khi job dọn
 * hết hạn chưa chạy; đường đọc này không UPDATE và không khóa ghi.
 * Caller không được tự suy reserved = 0 khi thiếu dữ liệu.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReservedQuantityQuery {

    private final InventoryHoldLineRepository lines;

    // --- Hàm phụ trợ ---

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    // --- Nghiệp vụ chính ---

    /** Reserved active theo khóa storeId -> productId -> quantity tại {@code now}. */
    public Map<String, Map<String, BigDecimal>> activeReserved(String merchantId,
                                                                Collection<String> storeIds,
                                                                Collection<String> productIds,
                                                                Instant now) {
        if (blank(merchantId) || storeIds == null || storeIds.isEmpty()
                || productIds == null || productIds.isEmpty() || now == null) {
            return Map.of();
        }
        Map<String, Map<String, BigDecimal>> result = new HashMap<>();
        for (Object[] row : lines.sumActiveReserved(merchantId, storeIds, productIds, now)) {
            result.computeIfAbsent((String) row[0], key -> new HashMap<>())
                    .put((String) row[1], (BigDecimal) row[2]);
        }
        // Trừ phần đã commit/release từng phần; âm là drift, không clamp.
        for (Object[] row : lines.sumSettled(merchantId, storeIds, productIds, now)) {
            Map<String, BigDecimal> byProduct = result.computeIfAbsent((String) row[0], key -> new HashMap<>());
            BigDecimal remaining = byProduct.getOrDefault((String) row[1], BigDecimal.ZERO)
                    .subtract((BigDecimal) row[2]);
            if (remaining.signum() < 0) {
                throw new IllegalStateException("RESERVATION_CAPACITY_DRIFT");
            }
            byProduct.put((String) row[1], remaining);
        }
        return result;
    }

    /** Reserved active tại thời điểm hiện tại. */
    public Map<String, Map<String, BigDecimal>> activeReserved(String merchantId,
                                                                Collection<String> storeIds,
                                                                Collection<String> productIds) {
        return activeReserved(merchantId, storeIds, productIds, Instant.now());
    }

    /** Reserved active của một Store/Product, dùng trong transaction giữ tồn. */
    public BigDecimal activeReserved(String merchantId, String storeId, String productId) {
        return activeReserved(merchantId, java.util.List.of(storeId), java.util.List.of(productId))
                .getOrDefault(storeId, Map.of())
                .getOrDefault(productId, BigDecimal.ZERO);
    }
}
