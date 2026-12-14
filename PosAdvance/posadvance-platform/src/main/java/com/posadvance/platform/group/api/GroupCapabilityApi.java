package com.posadvance.platform.group.api;

import java.util.Set;

public interface GroupCapabilityApi {
    enum Capability { FINANCE, SALES, INVENTORY }

    /** Module caller verifies tenant and authorization before calling within its write transaction. */
    void requireOperational(String groupId, String merchantId, String storeId, Capability capability);

    /** Initializes selection and activates only explicitly selected functions with verified readiness. */
    void configureForSetup(String groupId, String memberId, String merchantId, String storeId, Set<Capability> selected);

    /**
     * Trạng thái capability tách bạch bốn khái niệm (DEC-03): Selected do Group
     * chọn, Enabled là cấu hình đã bật, Readiness do module sở hữu xác minh,
     * Effective chỉ đúng khi cả ba cùng Group đang ACTIVE. Không suy diễn
     * readiness từ Selected/Enabled và không tạo readiness giả khi thiếu provider.
     */
    record CapabilityState(Capability capability, boolean selected, boolean enabled,
            boolean readiness, boolean effective, String readinessReason, String remediationAction) {
        public CapabilityState(Capability capability, boolean selected, boolean enabled,
                boolean readiness, boolean effective) {
            this(capability, selected, enabled, readiness, effective, null, null);
        }
    }

    /** Đọc trạng thái trong transaction ghi đang giữ khóa Group; thiếu/duplicate provider là lỗi rõ ràng. */
    CapabilityState state(String groupId, String merchantId, String storeId, Capability capability);
}
