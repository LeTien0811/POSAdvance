package com.posadvance.platform.membership.internal.service.role;

import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
