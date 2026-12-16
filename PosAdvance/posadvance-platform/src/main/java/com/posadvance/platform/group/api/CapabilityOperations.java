package com.posadvance.platform.group.api;

import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;

/** Implemented by the module that owns configuration and obligations for this capability. */
public interface CapabilityOperations {
    Capability capability();

    enum ReadinessScope { GROUP, MERCHANT, STORE }

    /** Phạm vi kiểm tra readiness, độc lập với nơi lưu cấu hình Enabled. */
    default java.util.Set<ReadinessScope> readinessScopes() {
        return java.util.Set.of(ReadinessScope.GROUP);
    }

    /** Called in a write transaction holding the Group lock before module locks. */
    boolean readyUnderLock(String groupId, String merchantId, String storeId);

    /** Checks all affected branches under the Group lock and any required module locks. */
    boolean canDeactivateUnderLock(String groupId);
}
