package com.posadvance.platform.product.api;

import com.posadvance.platform.product.api.enums.InventoryTrackingMode;

import java.util.Objects;
import java.util.UUID;

/**
 * Cổng chốt cấu hình Product cho một giao dịch tại Store.
 *
 * <p>Cấu hình gồm chế độ theo dõi tồn kho, đơn vị tính và chính sách chọn lô;
 * khi đã chốt (pin) vào chứng từ/giỏ hàng/đơn, các bước sau phải dùng đúng
 * bản chụp đó thay vì cấu hình hiện tại có thể đã thay đổi. Merchant và Store
 * truyền vào phải được đối chiếu với WorkingContext/actor và ownership của
 * Product; lệch tenant hoặc không tìm thấy cấu hình đã chốt phải fail-closed
 * bằng ngoại lệ, không tự thay bằng cấu hình hiện tại.</p>
 *
 * <p>Chưa có implementation và chưa có nguồn cấu hình tracking đã xác minh
 * (Product, Merchant assignment hay Store) nên đây là BLOCKED_DECISION;
 * caller hiện tại yêu cầu bean này nên luồng liên quan sẽ dừng thay vì chạy
 * với cấu hình bịa.</p>
 */
public interface ProductConfigurationApi {

    /**
     * Bản chụp cấu hình bất biến đã chốt cho một Product tại một Store.
     * {@code pickingPolicy} chỉ bắt buộc với chế độ theo lô (FIFO/FEFO);
     * các chế độ còn lại để trống.
     */
    record Snapshot(UUID id, InventoryTrackingMode trackingMode, String unitCode, String pickingPolicy,
                    String productKind) {

        public Snapshot(UUID id, InventoryTrackingMode trackingMode, String unitCode, String pickingPolicy) {
            this(id, trackingMode, unitCode, pickingPolicy, null);
        }

        public Snapshot {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(trackingMode, "trackingMode");
            if (unitCode == null || unitCode.isBlank()) {
                throw new IllegalArgumentException("unitCode is required");
            }
            boolean lotTracked = trackingMode == InventoryTrackingMode.BATCH
                    || trackingMode == InventoryTrackingMode.LOT_TRACKED;
            if (lotTracked && !"FIFO".equals(pickingPolicy) && !"FEFO".equals(pickingPolicy)) {
                throw new IllegalArgumentException("pickingPolicy must be FIFO or FEFO for lot-tracked products");
            }
            if (productKind != null && !"GOODS".equals(productKind) && !"SERVICE".equals(productKind)) {
                throw new IllegalArgumentException("productKind must be GOODS, SERVICE, or null");
            }
        }
    }

    /** Chốt cấu hình hiện tại của Product tại Store và trả bản chụp. */
    Snapshot pinCurrent(String merchantId, String storeId, String productId);

    /**
     * Yêu cầu cấu hình đã chốt vẫn đúng phạm vi Merchant/Store/Product.
     *
     * @return bản chụp đã chốt để caller kiểm tra tiếp
     * @throws RuntimeException nếu lệch tenant, sai Product hoặc không tồn tại
     */
    Snapshot requirePinned(String merchantId, String storeId, String productId, UUID configurationId);

    /** Đọc lại bản chụp lịch sử đã chốt, kể cả khi cấu hình hiện tại đã đổi. */
    Snapshot historical(String merchantId, String storeId, String productId, UUID configurationId);
}
