package com.posadvance.platform.finance.api.shift;

import com.posadvance.platform.common.context.CurrentActorContext;

public interface OperationalShiftGate {
    String EXEMPT = "OPERATIONAL_SHIFT_EXEMPT";

    boolean allows(CurrentActorContext actor, String storeId, boolean exempt);

    /** Khóa phiên trong transaction ghi của người dùng, tách khỏi provider callback. */
    void fence(String merchantId, String storeId);
}
