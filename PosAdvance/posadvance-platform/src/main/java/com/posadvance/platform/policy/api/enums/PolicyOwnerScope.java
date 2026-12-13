package com.posadvance.platform.policy.api.enums;

import com.posadvance.platform.common.enums.StringEnum;

/**
 * Owner scope representing ownership identity of the Policy.
 * - SYSTEM: System-wide default or mandatory policies. owner_id MUST be null.
 * - MERCHANT: Merchant-owned policies. owner_id is merchant UUID.
 * - STORE: Store-specific custom policies managed by authorized Manager.
 * owner_id is store UUID.
 */
public enum PolicyOwnerScope implements StringEnum {
    SYSTEM,
    MERCHANT,
    STORE
}
