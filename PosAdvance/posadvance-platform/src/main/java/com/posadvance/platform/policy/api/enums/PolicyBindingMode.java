package com.posadvance.platform.policy.api.enums;

/**
 * Binding mode for PolicyAssignment:
 * - FOLLOW_PUBLISHED: Automatically resolves to the latest effective published PolicyVersion.
 * - PINNED_VERSION: Binds strictly to a specific PolicyVersion (pinnedVersionId is required).
 */
public enum PolicyBindingMode {
    FOLLOW_PUBLISHED,
    PINNED_VERSION
}
