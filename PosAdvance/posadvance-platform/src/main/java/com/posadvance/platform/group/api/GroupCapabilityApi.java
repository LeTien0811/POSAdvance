package com.posadvance.platform.group.api;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.List;
import java.util.Set;

public interface GroupCapabilityApi {
    /**
     * Mã capability dạng record thay enum đóng (ARCH-01A): catalogue trong DB
     * quyết định capability nào tồn tại/đang hoạt động, còn hợp đồng JSON vẫn
     * là chuỗi thuần ("FINANCE") như enum cũ. So sánh bằng equals theo code,
     * không dùng identity (==) vì instance tạo từ JSON/DB không phải hằng số.
     */
    record Capability(String code) {
        public static final Capability FINANCE = new Capability("FINANCE");
        public static final Capability SALES = new Capability("SALES");
        public static final Capability INVENTORY = new Capability("INVENTORY");

        public Capability {
            if (code == null || !code.matches("[A-Z][A-Z0-9_]{1,63}")) {
                throw new IllegalArgumentException("CAPABILITY_CODE_INVALID");
            }
        }

        @JsonCreator
        public static Capability valueOf(String code) {
            return new Capability(code == null ? null : code.trim());
        }

        @JsonValue
        public String code() {
            return code;
        }

        /** Tương thích code cũ dùng enum name() khi ghi DB/log. */
        public String name() {
            return code;
        }

        /** Ba capability nền tảng đã seed trong catalogue V5_73. */
        public static List<Capability> values() {
            return List.of(FINANCE, SALES, INVENTORY);
        }
    }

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
