package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import org.junit.jupiter.api.Test;
import com.posadvance.platform.group.internal.repository.GroupCapabilityPersistence;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GroupCapabilitySelectionServiceTest {
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final GroupCapabilityPersistence persistence = mock(GroupCapabilityPersistence.class);
    private final GroupQueryApi groups = mock(GroupQueryApi.class);
    private final GroupCapabilitySelectionService service = new GroupCapabilitySelectionService(actors, authorization, persistence, mock(CapabilityProviderRegistry.class), mock(GroupCapabilityLifecycle.class), groups);

    private final CurrentActorContext groupOwner = new CurrentActorContext("GROUP", "subject", "member", null,
            "GROUP_OWNER", MembershipDomain.GROUP, null, null, null, 1L, null, null,
            "realm", "ACTIVE", null, null, "own-group", "working", "role");

    @Test
    void foreignGroupCannotExposeOrChangeCapabilitySelection() {
        when(actors.current()).thenReturn(groupOwner);

        assertThrows(BusinessException.class, () -> service.read("other-group"));
        assertThrows(BusinessException.class, () -> service.update("other-group", Capability.FINANCE, true));

        verifyNoInteractions(authorization, persistence);
    }

    @Test
    void suspendedGroupCannotChangeCapabilitySelection() {
        when(actors.current()).thenReturn(groupOwner);
        when(authorization.lockAndAuthorize("GROUP_MANAGEMENT", null, "subject"))
                .thenReturn(AuthorizationDecisionDto.permit(null, "member", "GROUP_OWNER"));
        when(groups.lockById("own-group"))
                .thenReturn(new GroupSummary("own-group", "G", "Asia/Ho_Chi_Minh", "INACTIVE", 2L));

        assertThrows(BusinessException.class, () -> service.update("own-group", Capability.FINANCE, true));

        verifyNoInteractions(persistence);
    }

    @Test
    void groupIdentityWithoutLockedGrantCannotWriteSelection() {
        when(actors.current()).thenReturn(groupOwner);

        assertThrows(BusinessException.class, () -> service.update("own-group", Capability.INVENTORY, true));

        verifyNoInteractions(persistence);
    }
}
