package com.posadvance.platform.merchant.internal.service;

import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.internal.repository.MerchantGroupAssignmentRepository;
import com.posadvance.platform.store.api.StoreQueryApi;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OrganizationBranchApiImplTest {
    private final MerchantQueryApi merchants = mock(MerchantQueryApi.class);
    private final MerchantGroupAssignmentRepository groupBindings = mock(MerchantGroupAssignmentRepository.class);
    private final GroupQueryApi groups = mock(GroupQueryApi.class);
    private final OrganizationBranchApiImpl branches = new OrganizationBranchApiImpl(
            merchants, mock(MerchantStoreAssignmentApi.class), groupBindings, groups, mock(StoreQueryApi.class));

    @Test
    void suspendedGroupExposesNoMerchantBranch() {
        when(groups.findById("g1")).thenReturn(Optional.of(
                new GroupSummary("g1", "G", "Asia/Ho_Chi_Minh", "INACTIVE", 1L)));
        assertEquals(List.of(), branches.findActiveMerchantIdsInGroup("g1"));
    }

    @Test
    void suspendedMerchantIsNotAnActiveBranchMember() {
        when(groups.findById("g1")).thenReturn(Optional.of(
                new GroupSummary("g1", "G", "Asia/Ho_Chi_Minh", "ACTIVE", 1L)));
        when(groupBindings.findActiveMerchantIds("g1")).thenReturn(List.of("m-active", "m-suspended"));
        when(merchants.findById("m-active")).thenReturn(Optional.of(
                new MerchantSummaryDto("m-active", "A", null, MerchantStatus.ACTIVE)));
        when(merchants.findById("m-suspended")).thenReturn(Optional.of(
                new MerchantSummaryDto("m-suspended", "B", null, MerchantStatus.SUSPENDED)));
        assertEquals(List.of("m-active"), branches.findActiveMerchantIdsInGroup("g1"));
    }
}
