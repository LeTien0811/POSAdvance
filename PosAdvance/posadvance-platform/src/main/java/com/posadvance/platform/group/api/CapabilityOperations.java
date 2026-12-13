package com.posadvance.platform.group.api;

import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;

/** Implemented by the module that owns configuration and obligations for this capability. */
public interface CapabilityOperations {
    Capability capability();

    /** Called in a write transaction holding the Group lock before module locks. */
    boolean readyUnderLock(String groupId, String merchantId, String storeId);

    /** Checks all affected branches under the Group lock and any required module locks. */
    boolean canDeactivateUnderLock(String groupId);
}
