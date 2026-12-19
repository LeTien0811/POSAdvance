package com.posadvance.platform.membership.internal.service.role;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class MemberRoleImpactHolderCountTest {

    // jdbc null: các trường hợp rỗng phải trả về trước khi chạm DB,
    // không sinh IN () rỗng.
    private final MemberRoleImpactApiImpl impact = new MemberRoleImpactApiImpl(null);

    @Test
    void emptyInputsReturnEmptyWithoutQuery() {
        assertTrue(impact.countHoldersInSpaces(List.of(), List.of("g1"), List.of(), List.of()).isEmpty());
        assertTrue(impact.countHoldersInSpaces(List.of("r1"), List.of(), List.of(), List.of()).isEmpty());
        assertTrue(impact.countHoldersInSpaces(null, null, null, null).isEmpty());
    }

    @Test
    void blankAndNullEntriesAreFilteredBeforeEmptyInGuard() {
        // Toàn bộ entry rỗng/null bị lọc trước guard: vẫn không chạm DB,
        // không sinh IN () và không đếm holder của không gian không xác định.
        assertTrue(impact.countHoldersInSpaces(
                Arrays.asList(null, "", "  "), List.of("g1"), List.of(), List.of()).isEmpty());
        assertTrue(impact.countHoldersInSpaces(List.of("r1"),
                Arrays.asList(null, " "), Arrays.asList(""), List.of()).isEmpty());
        assertTrue(impact.countHoldersInSpaces(List.of("r1"), null, null, null).isEmpty());
    }

    @Test
    void dependenciesHasAnyCoversEveryRetirementSource() {
        var none = new com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi
                .Dependencies(0, 0, 0, 0);
        assertFalse(none.hasAny());
        assertTrue(new com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi
                .Dependencies(1, 0, 0, 0).hasAny());
        assertTrue(new com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi
                .Dependencies(0, 1, 0, 0).hasAny());
        assertTrue(new com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi
                .Dependencies(0, 0, 1, 0).hasAny());
        assertTrue(new com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi
                .Dependencies(0, 0, 0, 1).hasAny());
    }
}
