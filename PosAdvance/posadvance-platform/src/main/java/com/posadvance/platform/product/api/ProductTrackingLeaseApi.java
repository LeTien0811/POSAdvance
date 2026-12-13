package com.posadvance.platform.product.api;

import com.posadvance.platform.product.api.enums.InventoryTrackingMode;

import java.util.Collection;
import java.util.Map;

/**
 * Cổng khóa chế độ theo dõi tồn kho của Product trong transaction hiện tại.
 *
 * <p>Dùng khi giữ tồn kho (reservation): chế độ theo dõi phải được khóa đọc
 * để không đổi giữa lúc kiểm tra và lúc ghi giữ chỗ. Merchant/Store phải khớp
 * WorkingContext/actor và Product phải thuộc Merchant đó; Product ngoài phạm
 * vi không được trả chế độ của tenant khác. Caller coi mọi Product không có
 * trong kết quả hoặc không phải TRACKED là chưa đủ điều kiện giữ tồn vật lý.</p>
 *
 * <p>Chưa có implementation vì nguồn cấu hình tracking chưa được xác minh
 * (xem ProductConfigurationApi); đây là BLOCKED_DECISION, không tạo bản giả
 * trả TRACKED cho mọi Product.</p>
 */
public interface ProductTrackingLeaseApi {

    /**
     * Khóa và trả chế độ theo dõi theo từng Product trong phạm vi tenant.
     * Phải chạy trong transaction của caller để khóa có hiệu lực tới khi commit.
     */
    Map<String, InventoryTrackingMode> lockTracking(
            String merchantId, String storeId, Collection<String> productIds);
}
