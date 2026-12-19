package com.posadvance.platform.price.internal.service;

import java.util.Collection;
import java.util.TreeSet;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;

/**
 * Chốt chặn ghi chương trình khuyến mãi (Đợt 5 Commit 2b): thứ tự
 * khóa binding là Product FOR SHARE (productId tăng dần, qua
 * PricingUnitResolver/ProductCatalogQueryApi ở caller) → advisory
 * lock Promotion hai tham số {@code pg_advisory_xact_lock(PROM_NS,
 * hashtext(scopeKey))} theo scopeKey → hàng Promotion FOR UPDATE →
 * items/stores. Advisory lock theo scope chống race
 * publish/cancel/clone/update/delete trong cùng phạm vi; nhiều
 * scopeKey (đổi phạm vi khi sửa) khóa theo thứ tự tăng dần chống
 * deadlock. expectedVersion thiếu 400/lệch 409.
 */
@Component
public class PromotionWriteSupport {

    /** Namespace advisory lock riêng Promotion ("PROM"), khác Pricing. */
    static final int PROMOTION_NS = 0x50524F4D;

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Khóa phạm vi chương trình: Chuỗi + scopeType + danh sách Điểm
     * đã sắp xếp (phạm vi Chuỗi dùng "-"). Cùng phạm vi thì cùng
     * khóa bất kể chương trình nào, để publish/cancel/clone không
     * đua nhau trên cùng tập Điểm.
     */
    public static String scopeKey(String merchantId, PromotionScopeType scopeType,
            Collection<String> storeIds) {
        String stores = "-";
        if (scopeType == PromotionScopeType.STORE && storeIds != null
                && !storeIds.isEmpty()) {
            stores = String.join(",", new TreeSet<>(storeIds));
        }
        return merchantId + "|" + (scopeType == null ? "-" : scopeType.name())
                + "|" + stores;
    }

    /** Khóa advisory một scopeKey; gọi sau khóa Product FOR SHARE. */
    public void advisoryLock(String scopeKey) {
        entityManager.createNativeQuery(
                "select pg_advisory_xact_lock(?1, hashtext(?2))")
                .setParameter(1, PROMOTION_NS)
                .setParameter(2, scopeKey)
                .getSingleResult();
    }

    /** Khóa nhiều scopeKey đúng thứ tự tăng dần chống deadlock. */
    public void advisoryLockAll(Collection<String> scopeKeys) {
        if (scopeKeys == null) {
            return;
        }
        for (String scopeKey : new TreeSet<>(scopeKeys)) {
            advisoryLock(scopeKey);
        }
    }

    /**
     * expectedVersion bắt buộc mọi ghi sửa trạng thái/nội dung của
     * chương trình đã tồn tại: thiếu 400, lệch 409, khớp mới qua.
     */
    public static void requireExpectedVersion(Long expectedVersion, Long currentVersion) {
        if (expectedVersion == null) {
            throw new BusinessException(
                    "Thiếu expectedVersion; tải lại chương trình khuyến mãi "
                            + "để lấy phiên bản hiện tại rồi thử lại.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_EXPECTED_VERSION_REQUIRED");
        }
        if (currentVersion == null || !expectedVersion.equals(currentVersion)) {
            throw new BusinessException(
                    "Chương trình khuyến mãi đã bị thay đổi (phiên bản hiện tại "
                            + currentVersion + ", expectedVersion " + expectedVersion
                            + "); tải lại rồi thử lại.",
                    HttpStatus.CONFLICT, "PROMOTION_VERSION_CONFLICT");
        }
    }
}
