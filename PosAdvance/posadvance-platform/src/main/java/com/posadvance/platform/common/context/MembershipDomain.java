package com.posadvance.platform.common.context;

/**
 * Native ownership, never inferred from Realm role, role label or membership
 * scope.
 */
public enum MembershipDomain {
    SYSTEM, MERCHANT, STORE, GROUP
}
