package com.posadvance.platform.price.internal.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.api.PricingQueryApi.ProductUnitKey;
import com.posadvance.platform.price.internal.entity.ScheduledProductPricing;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;

/**
 * Chốt chặn ghi giá dùng chung (Đợt 4 Commit 2b, kế hoạch Mục
 * 5.2/12.4): thứ tự khóa Product (productId tăng dần, FOR SHARE qua
 * ProductCatalogQueryApi ở caller) trước advisory lock Pricing hai
 * tham số {@code pg_advisory_xact_lock(PRICING_NS, hashtext(scopeKey))},
 * validate giá MANUAL/không âm/đúng scale, expectedVersion thiếu
 * 400/lệch 409, chồng lịch 409 PRICE_SCHEDULE_OVERLAP kèm khoảng
 * xung đột (kể cả va chạm exclusion lúc flush, không 500), trạng
 * thái hiển thị EXPIRED tính động.
 */
@Component
public class PricingWriteSupport {

    /** Namespace advisory lock riêng module Pricing ("PRIC"). */
    static final int PRICING_NS = 0x50524943;

    /** Scale cột giá hiện hữu (precision 19, scale 4). */
    static final int PRICE_SCALE = 4;

    @PersistenceContext
    private EntityManager entityManager;

    /** Khóa advisory theo scope giá; gọi sau khóa Product FOR SHARE. */
    public void advisoryLock(String merchantId, String storeId,
            String productId, String unitCode) {
        String scopeKey = merchantId + "|" + (storeId == null ? "-" : storeId)
                + "|" + productId + "|" + unitCode;
        entityManager.createNativeQuery(
                "select pg_advisory_xact_lock(?1, hashtext(?2))")
                .setParameter(1, PRICING_NS)
                .setParameter(2, scopeKey)
                .getSingleResult();
    }

    /** Bulk: khóa advisory đúng thứ tự đã sắp xếp chống deadlock. */
    public void advisoryLockAll(String merchantId, List<BulkKey> sortedKeys) {
        for (BulkKey key : sortedKeys) {
            advisoryLock(merchantId, key.storeId(), key.productId(), key.unitCode());
        }
    }

    /** Khóa bulk (storeId null = tầng Chuỗi Kinh Doanh). */
    public record BulkKey(String storeId, String productId, String unitCode) {
    }

    /**
     * Thứ tự khóa bulk binding (Mục 12.4): store_id nullsFirst ->
     * product_id -> unit_code. Trộn cấp Chuỗi và Điểm không NPE.
     */
    public static final Comparator<BulkKey> BULK_ORDER = Comparator
            .comparing(BulkKey::storeId, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(BulkKey::productId)
            .thenComparing(BulkKey::unitCode);

    /** Giá ghi Đợt 4: MANUAL, không âm (giá 0 hợp lệ), đúng scale. */
    public static void requireManualPrice(BigDecimal price, PricingMode mode) {
        if (mode != null && mode != PricingMode.MANUAL) {
            throw new BusinessException(
                    "Chỉ hỗ trợ pricingMode MANUAL ở Đợt 4; mode " + mode
                            + " chưa được mở.",
                    HttpStatus.BAD_REQUEST, "PRICE_MODE_NOT_SUPPORTED");
        }
        requirePrice(price);
    }

    public static void requirePrice(BigDecimal price) {
        if (price == null || price.signum() < 0) {
            throw new BusinessException(
                    "Giá bán không được âm (giá 0 hợp lệ cho hàng tặng/dịch vụ miễn phí).",
                    HttpStatus.BAD_REQUEST, "PRICE_INVALID");
        }
        if (price.stripTrailingZeros().scale() > PRICE_SCALE) {
            throw new BusinessException(
                    "Giá bán vượt quá " + PRICE_SCALE + " chữ số thập phân cho phép.",
                    HttpStatus.BAD_REQUEST, "PRICE_SCALE_INVALID");
        }
    }

    /**
     * expectedVersion: bản ghi đã tồn tại thì thiếu 400, lệch 409;
     * tạo mới thì expectedVersion phải vắng hoặc 0, khác đi là 409
     * (client đang sửa bản ghi mình tưởng đã có).
     */
    public static void requireExpectedVersion(Long expectedVersion, Long currentVersion,
            String label) {
        if (currentVersion == null) {
            if (expectedVersion != null && expectedVersion != 0L) {
                throw new BusinessException(
                        label + " chưa tồn tại nhưng expectedVersion=" + expectedVersion
                                + "; tải lại bảng giá rồi thử lại.",
                        HttpStatus.CONFLICT, "PRICE_VERSION_CONFLICT");
            }
            return;
        }
        if (expectedVersion == null) {
            throw new BusinessException(
                    "Thiếu expectedVersion khi sửa " + label
                            + "; tải lại bảng giá để lấy phiên bản hiện tại.",
                    HttpStatus.BAD_REQUEST, "PRICE_EXPECTED_VERSION_REQUIRED");
        }
        if (!expectedVersion.equals(currentVersion)) {
            throw new BusinessException(
                    label + " đã bị thay đổi (phiên bản hiện tại " + currentVersion
                            + ", expectedVersion " + expectedVersion
                            + "); tải lại bảng giá rồi thử lại.",
                    HttpStatus.CONFLICT, "PRICE_VERSION_CONFLICT");
        }
    }

    /** 409 chồng lịch kèm khoảng xung đột máy đọc cho FE. */
    public static BusinessException overlap(Instant startsAt, Instant endsAt,
            ScheduledProductPricing conflicting) {
        LocalDateTime startLocal = ScheduledProductPricing.toLocal(startsAt);
        LocalDateTime endLocal = ScheduledProductPricing.toLocal(endsAt);
        String conflictStart = conflicting == null ? null
                : String.valueOf(conflicting.startsAtLocal());
        String conflictEnd = conflicting == null ? null
                : String.valueOf(conflicting.endsAtLocal());
        return new BusinessException(
                "Lịch giá [" + startLocal + " - " + endLocal
                        + ") chồng với lịch giá đang hiệu lực"
                        + (conflicting == null ? ""
                                : " ID=" + conflicting.getId()
                                        + " [" + conflictStart + " - " + conflictEnd + ")")
                        + "; chọn khoảng thời gian khác hoặc dừng lịch đang hiệu lực trước.",
                HttpStatus.CONFLICT, "PRICE_SCHEDULE_OVERLAP",
                Map.of("startsAt", String.valueOf(startLocal),
                        "endsAt", String.valueOf(endLocal),
                        "conflictingScheduleId",
                        conflicting == null ? "" : conflicting.getId(),
                        "conflictingStartsAt", conflictStart == null ? "" : conflictStart,
                        "conflictingEndsAt", conflictEnd == null ? "" : conflictEnd));
    }

    /**
     * Map va chạm exclusion/unique lúc flush thành 409, không để 500
     * (chốt chặn kỹ thuật 3): lịch -> PRICE_SCHEDULE_OVERLAP, giá
     * base trùng khóa -> PRICE_DUPLICATE_KEY.
     */
    public static BusinessException mapFlushConflict(
            DataIntegrityViolationException ex, boolean schedule,
            Instant startsAt, Instant endsAt) {
        if (schedule) {
            return overlap(startsAt, endsAt, null);
        }
        return new BusinessException(
                "Giá cho cặp sản phẩm/đơn vị này vừa được tạo bởi thao tác khác; "
                        + "tải lại bảng giá rồi thử lại.",
                HttpStatus.CONFLICT, "PRICE_DUPLICATE_KEY");
    }

    /** EXPIRED hiển thị tính động: ACTIVE và endsAt <= now (Mục 12.3). */
    public static String displayStatus(PricingStatus status, Instant endsAt, Instant now) {
        if (status == PricingStatus.ACTIVE && endsAt != null && !endsAt.isAfter(now)) {
            return "EXPIRED";
        }
        return status == null ? null : status.name();
    }

    /** Lịch đang chạy [startsAt, endsAt) tại now. */
    public static boolean isRunning(ScheduledProductPricing schedule, Instant now) {
        return schedule.getStatus() == PricingStatus.ACTIVE
                && schedule.getStartsAt() != null && schedule.getEndsAt() != null
                && !schedule.getStartsAt().isAfter(now)
                && now.isBefore(schedule.getEndsAt());
    }

    /** Chuẩn hóa khóa cặp sản phẩm/đơn vị cho so trùng bulk. */
    public static ProductUnitKey key(String productId, String unitCode) {
        return new ProductUnitKey(productId, unitCode);
    }
}
