package com.posadvance.platform.group.api;

import java.util.Set;

public interface GroupCapabilityApi {
    record Capability(String code) implements Comparable<Capability> {
        public static final Capability FINANCE = new Capability("FINANCE");
        public static final Capability SALES = new Capability("SALES");
        public static final Capability INVENTORY = new Capability("INVENTORY");
        public static final Capability ACCOUNTING = new Capability("ACCOUNTING");

        public Capability {
            if (code == null || !code.matches("[A-Z][A-Z0-9_]{0,31}")) {
                throw new IllegalArgumentException("Invalid capability code");
            }
        }

        @com.fasterxml.jackson.annotation.JsonCreator(mode = com.fasterxml.jackson.annotation.JsonCreator.Mode.DELEGATING)
        public static Capability valueOf(String code) {
            return new Capability(code);
        }

        @com.fasterxml.jackson.annotation.JsonValue
        public String name() {
            return code;
        }

        @Override
        public int compareTo(Capability other) {
            return code.compareTo(other.code());
        }
    }

    /**
     * Module caller verifies tenant and authorization before calling within its
     * write transaction.
     */
    void requireOperational(String groupId, String merchantId, String storeId, Capability capability);

    /**
     * Initializes selection and activates only explicitly selected functions with
     * verified readiness.
     */
    void configureForSetup(String groupId, String memberId, String merchantId, String storeId,
            Set<Capability> selected);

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

    /**
     * Đọc trạng thái trong transaction ghi đang giữ khóa Group; thiếu/duplicate
     * provider là lỗi rõ ràng.
     */
    CapabilityState state(String groupId, String merchantId, String storeId, Capability capability);

    /**
     * Đọc thuần tập capability đã chọn của Group, không khóa scope: dùng để
     * tính cờ grantable/disabledReason ở API đọc role/permission. Không
     * phải bằng chứng Effective và không thay thế {@link #state} ở luồng
     * ghi. groupId null/rỗng trả tập rỗng (fail-closed).
     */
    default java.util.Set<Capability> selectedCapabilities(String groupId) {
        return java.util.Set.of();
    }
}
