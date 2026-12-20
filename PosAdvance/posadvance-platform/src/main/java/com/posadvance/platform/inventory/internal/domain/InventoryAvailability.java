package com.posadvance.platform.inventory.internal.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Quy tắc khả dụng và vòng đời reservation DEC-09/BUG-008.
 * Available = sellable on-hand - matching active reserved; dữ liệu lệch bị
 * báo lỗi, tuyệt đối không clamp về 0 hay bịa reserved = 0.
 */
public final class InventoryAvailability {

    /** TTL mặc định của payment reservation; cấu hình runtime có thể ghi đè. */
    public static final Duration DEFAULT_PAYMENT_RESERVATION_TTL = Duration.ofMinutes(30);

    private InventoryAvailability() {
    }

    // --- Hàm phụ trợ ---

    private static void requireQuantity(BigDecimal value, String code) {
        if (value == null || value.signum() < 0) throw new IllegalArgumentException(code);
    }

    // --- Nghiệp vụ chính ---

    /** Tính available và phát hiện drift thay vì che giấu bằng clamp. */
    public static BigDecimal available(BigDecimal sellableOnHand, BigDecimal activeReserved) {
        requireQuantity(sellableOnHand, "SELLABLE_ON_HAND_NEGATIVE_NOT_ALLOWED_V1");
        requireQuantity(activeReserved, "ACTIVE_RESERVED_INVALID");
        BigDecimal available = sellableOnHand.subtract(activeReserved);
        if (available.signum() < 0) {
            throw new IllegalStateException("RESERVATION_CAPACITY_DRIFT");
        }
        return available;
    }

    /** Draft cart không giữ tồn; chỉ payment/order obligation mới được reservation. */
    public static void requireReservableReference(String referenceType) {
        if ("CART".equals(referenceType)) {
            throw new IllegalArgumentException("DRAFT_CART_NO_RESERVATION");
        }
        if (!"ORDER".equals(referenceType) && !"PAYMENT".equals(referenceType)) {
            throw new IllegalArgumentException("RESERVATION_REFERENCE_TYPE_UNSUPPORTED");
        }
    }

    /** Reservation còn active trong nửa khoảng [createdAt, createdAt + TTL). */
    public static boolean isActive(Instant createdAt, Instant now, Duration ttl) {
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(now, "now");
        Duration effective = ttl == null ? DEFAULT_PAYMENT_RESERVATION_TTL : ttl;
        if (effective.isZero() || effective.isNegative()) {
            throw new IllegalArgumentException("RESERVATION_TTL_INVALID");
        }
        return !now.isBefore(createdAt) && now.isBefore(createdAt.plus(effective));
    }

    /** Reservation quá hạn tường minh {@code expiresAt} (nửa khoảng [createdAt, expiresAt)). */
    public static boolean isExpired(Instant expiresAt, Instant now) {
        Objects.requireNonNull(expiresAt, "expiresAt");
        Objects.requireNonNull(now, "now");
        return !now.isBefore(expiresAt);
    }

    /**
     * Số bán được theo đơn vị bán từ tồn khả dụng cơ sở: chia hệ số quy đổi
     * và làm tròn xuống scale 4, không bao giờ làm tròn lên gây bán vượt tồn.
     */
    public static BigDecimal sellableQuantity(BigDecimal availableBase, BigDecimal conversionRate) {
        requireQuantity(availableBase, "AVAILABLE_BASE_INVALID");
        if (conversionRate == null || conversionRate.compareTo(BigDecimal.ONE) < 0) {
            throw new IllegalArgumentException("CONVERSION_RATE_INVALID");
        }
        return availableBase.divide(conversionRate, 4, RoundingMode.DOWN);
    }

    /** Mốc cắt truy vấn batch: header tạo sau mốc này mới còn active tại {@code now}. */
    public static Instant activeCreatedAfter(Instant now, Duration ttl) {
        Objects.requireNonNull(now, "now");
        Duration effective = ttl == null ? DEFAULT_PAYMENT_RESERVATION_TTL : ttl;
        if (effective.isZero() || effective.isNegative()) {
            throw new IllegalArgumentException("RESERVATION_TTL_INVALID");
        }
        return now.minus(effective);
    }

    /**
     * Sổ chuyển trạng thái từng phần exactly-once: mỗi requestKey chỉ áp một
     * lần, tổng commit + release không vượt số đã giữ và phần còn lại không âm.
     */
    public record PartialTransition(BigDecimal held, BigDecimal committed, BigDecimal released) {
        public PartialTransition {
            requireQuantity(held, "HELD_QUANTITY_INVALID");
            requireQuantity(committed, "COMMITTED_QUANTITY_INVALID");
            requireQuantity(released, "RELEASED_QUANTITY_INVALID");
            if (committed.add(released).compareTo(held) > 0) {
                throw new IllegalArgumentException("PARTIAL_TRANSITION_EXCEEDS_HELD");
            }
        }

        public BigDecimal remaining() {
            return held.subtract(committed).subtract(released);
        }

        public PartialTransition commit(BigDecimal quantity) {
            requirePositiveTransition(quantity);
            return new PartialTransition(held, committed.add(quantity), released);
        }

        public PartialTransition release(BigDecimal quantity) {
            requirePositiveTransition(quantity);
            return new PartialTransition(held, committed, released.add(quantity));
        }

        public boolean terminal() {
            return remaining().signum() == 0;
        }

        private static void requirePositiveTransition(BigDecimal quantity) {
            if (quantity == null || quantity.signum() <= 0) {
                throw new IllegalArgumentException("PARTIAL_TRANSITION_QUANTITY_INVALID");
            }
        }
    }
}
