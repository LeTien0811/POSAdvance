package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.enums.ProductKind;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Phân giải khả năng kinh doanh Hàng hóa (GOODS) / Dịch vụ (SERVICE) từ
 * Business Activity authoritative
 * của Merchant (và tùy chọn thông tin availability theo Store), tuyệt đối không
 * suy luận từ tên Store
 * hay danh sách sản phẩm đang có.
 */
@Service
@RequiredArgsConstructor
public class ProductCapabilityService {

    private final JdbcTemplate jdbc;
    private final CurrentActorContextProvider actorProvider;

    public record ProductKindCapability(
            String mode,
            boolean configured,
            List<ProductKind> allowedKinds,
            ProductKind defaultKind,
            List<String> activityGroupCodes,
            String message) {
        public boolean supports(ProductKind kind) {
            return configured && kind != null && allowedKinds.contains(kind);
        }
    }

    @Transactional(readOnly = true)
    public ProductKindCapability resolveForCurrentMerchant() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null || actor.merchantId() == null || actor.merchantId().isBlank()) {
            throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN,
                    "PRODUCT_ACCESS_DENIED");
        }
        return resolveForMerchant(actor.merchantId().trim());
    }

    @Transactional(readOnly = true)
    public ProductKindCapability resolveForMerchant(String merchantId) {
        List<String> groupCodes = jdbc.queryForList("""
                SELECT DISTINCT upper(ba.group_code)
                FROM merchants_schema.merchant_business_activities mba
                JOIN merchants_schema.business_activities ba ON ba.activities_id = mba.activities_id
                WHERE mba.merchant_id = ?
                  AND upper(COALESCE(ba.status, 'ACTIVE')) = 'ACTIVE'
                ORDER BY 1
                """, String.class, merchantId);

        if (groupCodes.isEmpty()) {
            // Kiểm tra dự phòng trường hợp hoạt động chỉ mới gắn ở cấp Store thuộc
            // Merchant.
            groupCodes = jdbc.queryForList("""
                    SELECT DISTINCT upper(ba.group_code)
                    FROM merchants_schema.store_business_activities sba
                    JOIN merchants_schema.stores s ON s.store_id = sba.store_id
                    JOIN merchants_schema.business_activities ba ON ba.activities_id = sba.activities_id
                    WHERE s.merchant_id = ?
                      AND upper(COALESCE(ba.status, 'ACTIVE')) = 'ACTIVE'
                    ORDER BY 1
                    """, String.class, merchantId);
        }

        if (groupCodes.isEmpty()) {
            return new ProductKindCapability(
                    "UNCONFIGURED",
                    false,
                    List.of(),
                    null,
                    List.of(),
                    "Chưa xác định được ngành nghề kinh doanh của đơn vị. Vui lòng hoàn thiện cấu hình hoạt động kinh doanh trước khi tạo sản phẩm.");
        }

        Set<ProductKind> allowed = new LinkedHashSet<>();
        for (String group : groupCodes) {
            String normalized = group == null ? "" : group.trim().toUpperCase(Locale.ROOT);
            switch (normalized) {
                case "SALES", "OPERATIONS", "RETAIL", "GOODS" -> allowed.add(ProductKind.GOODS);
                case "SERVICE", "RENTAL" -> allowed.add(ProductKind.SERVICE);
                case "OTHER" -> {
                    allowed.add(ProductKind.GOODS);
                    allowed.add(ProductKind.SERVICE);
                }
                default -> {
                    // Không suy diễn nhóm lạ.
                }
            }
        }

        if (allowed.isEmpty()) {
            return new ProductKindCapability(
                    "UNCONFIGURED",
                    false,
                    List.of(),
                    null,
                    groupCodes,
                    "Cấu hình hoạt động kinh doanh hiện tại chưa ánh xạ loại Hàng hóa/Dịch vụ hợp lệ.");
        }

        List<ProductKind> allowedList = new ArrayList<>(allowed);
        if (allowedList.size() == 1) {
            ProductKind single = allowedList.getFirst();
            return new ProductKindCapability(
                    single == ProductKind.GOODS ? "GOODS_ONLY" : "SERVICE_ONLY",
                    true,
                    allowedList,
                    single,
                    groupCodes,
                    null);
        }
        return new ProductKindCapability("MIXED", true, allowedList, null, groupCodes, null);
    }
}
