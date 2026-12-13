package com.posadvance.platform.policy.api.enums;

import com.posadvance.platform.common.enums.StringEnum;

/**
 * Merge semantics when evaluating policy resolution across hierarchy:
 * - REPLACE_ALLOWED: Lower scope may override higher scope within allowed
 * boundaries.
 * - STRICTER_ONLY: Lower scope can only tighten constraints, never relax them.
 * - INTERSECTION: All mandatory conditions from all scopes must be satisfied
 * simultaneously.
 * - NON_OVERRIDABLE: Base constraint is immutable and cannot be overridden by
 * lower scopes.
 */
public enum PolicyMergeStrategy implements StringEnum {
    REPLACE_ALLOWED,
    STRICTER_ONLY,
    INTERSECTION,
    NON_OVERRIDABLE
}
