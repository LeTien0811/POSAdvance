package com.posadvance.platform.membership.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;

/**
 * WC-03: danh bạ member thu hẹp đúng cây con của đích header đã xác thực;
 * bộ lọc level chỉ giao với cây con, không mở sang nhánh anh em.
 */
class CustomerMemberDirectoryControllerTest {
    private final MemberQueryApi members = mock(MemberQueryApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final CustomerMemberDirectoryController controller =
            new CustomerMemberDirectoryController(members, actors, branches);

    private void groupOwner() {
        when(actors.current()).thenReturn(new CurrentActorContext("GROUP", "subject", "membership",
                null, "GROUP_OWNER", null, null, null, null, null, null, null, null, null, null,
                null, "g1", "working", "role"));
        when(members.directory(any(), any(), any(), any(), any(), eq(true), any()))
                .thenReturn(Page.empty());
    }

    @SuppressWarnings("unchecked")
    private Set<String> capturedScope() {
        ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(members).directory(captor.capture(), any(), any(), any(), any(), eq(true), any());
        return Set.copyOf(captor.getValue());
    }

    @Test
    void merchantHeaderNarrowsToItsSubtreeOnly() {
        groupOwner();
        when(branches.findActiveMerchantBranch("m1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g1", "m1", null)));
        when(branches.findActiveStoreIdsInMerchant("m1")).thenReturn(List.of("s1"));

        // level=STORE là bộ lọc cũ: chỉ giao với cây con m1, member của
        // Merchant anh em m2/Store s2 không lọt vào scope.
        controller.search("MERCHANT", "m1", "STORE", null, null, "name", "asc", 0, 20);

        assertEquals(Set.of("m1", "s1"), capturedScope());
    }

    @Test
    void storeHeaderNarrowsToSingleStoreEvenWithGroupLevelFilter() {
        groupOwner();
        when(branches.findActiveStoreBranch("s1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g1", "m1", "s1")));

        controller.search("STORE", "s1", "GROUP", null, null, "name", "asc", 0, 20);

        assertEquals(Set.of("s1"), capturedScope());
    }
}
