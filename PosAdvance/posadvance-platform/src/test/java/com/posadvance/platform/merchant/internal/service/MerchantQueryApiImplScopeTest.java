package com.posadvance.platform.merchant.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.dto.MemberAssignment;
import com.posadvance.platform.membership.api.dto.MembershipDto;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.membership.api.merchant.MerchantAssignmentQueryApi;
import com.posadvance.platform.membership.api.store.StoreAssignmentQueryApi;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.merchant.internal.entity.Merchant;
import com.posadvance.platform.merchant.internal.entity.MerchantStoreAssignment;
import com.posadvance.platform.merchant.internal.repository.MerchantGroupAssignmentRepository;
import com.posadvance.platform.merchant.internal.repository.MerchantRepository;
import com.posadvance.platform.merchant.internal.repository.MerchantStoreAssignmentRepository;
import com.posadvance.platform.merchant.internal.spec.MerchantSearchSpec;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Regression source cho truy vấn Store/Membership qua MerchantQueryApi
 * (NOT_RUN): Store/Membership của tenant khác không được lộ qua batch read,
 * binding ACTIVE là bằng chứng ownership duy nhất. Mock in-memory, không
 * database/Keycloak/mạng.
 */
class MerchantQueryApiImplScopeTest {

    private final MerchantRepository merchants = mock(MerchantRepository.class);
    private final MerchantGroupAssignmentRepository groupBindings =
            mock(MerchantGroupAssignmentRepository.class);
    private final MerchantStoreAssignmentRepository storeBindings =
            mock(MerchantStoreAssignmentRepository.class);
    private final StoreQueryApi stores = mock(StoreQueryApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final MemberQueryApi members = mock(MemberQueryApi.class);
    private final MerchantAssignmentQueryApi merchantAssignments =
            mock(MerchantAssignmentQueryApi.class);
    private final StoreAssignmentQueryApi storeAssignments = mock(StoreAssignmentQueryApi.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<MerchantAssignmentQueryApi> merchantAssignmentsProvider =
            mock(ObjectProvider.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<StoreAssignmentQueryApi> storeAssignmentsProvider =
            mock(ObjectProvider.class);

    private final MerchantQueryApiImpl query = new MerchantQueryApiImpl(
            merchants, groupBindings, mock(MerchantSearchSpec.class), storeBindings, stores,
            mock(GroupQueryApi.class), actors, members,
            merchantAssignmentsProvider, storeAssignmentsProvider);

    private MerchantStoreAssignment binding(String merchantId, String storeId) {
        MerchantStoreAssignment binding = new MerchantStoreAssignment();
        binding.setMerchantId(merchantId);
        binding.setStoreId(storeId);
        binding.setStatus("ACTIVE");
        return binding;
    }

    private StoreSummaryDto store(String storeId, String name) {
        return new StoreSummaryDto(storeId, name, null, null, null, StoreStatus.ACTIVE,
                "header", "footer", "Asia/Ho_Chi_Minh", null, 1L, null, null, null, null);
    }

    @BeforeEach
    void setUp() {
        when(merchantAssignmentsProvider.getObject()).thenReturn(merchantAssignments);
        when(storeAssignmentsProvider.getObject()).thenReturn(storeAssignments);
        CurrentActorContext actor = new CurrentActorContext(
                "MERCHANT", "subject-1", "member-1", "merchant-1", "MERCHANT_STAFF",
                null, null, null, null, null, null, null, null, "ACTIVE", null, null,
                null, "working-1", "role-1");
        when(actors.current()).thenReturn(actor);
        Merchant merchant = new Merchant();
        merchant.setMerchantId("merchant-1");
        merchant.setStatus("ACTIVE");
        when(merchants.findByMerchantId("merchant-1")).thenReturn(Optional.of(merchant));
        when(groupBindings.findByMerchantIdOrderByApprovedAtDesc("merchant-1"))
                .thenReturn(List.of());
    }

    @Test
    void storeOfOtherTenantIsHiddenFromBatchRead() {
        when(storeBindings.findByStoreIdInAndStatus(any(), eq("ACTIVE"))).thenReturn(List.of(
                binding("merchant-1", "store-1"), binding("merchant-2", "store-2")));
        when(stores.findStoresByIds(any())).thenReturn(Map.of("store-1", store("store-1", "Cửa hàng 1")));

        Map<String, ?> result = query.findStoresByIds(List.of("store-1", "store-2"));

        assertEquals(1, result.size());
        assertTrue(result.containsKey("store-1"));
        assertFalse(result.containsKey("store-2"));
    }

    @Test
    void isStoreActiveRequiresBindingMerchantAndStoreActive() {
        when(storeBindings.findByStoreIdAndStatus("store-1", "ACTIVE"))
                .thenReturn(List.of(binding("merchant-1", "store-1")));
        when(stores.findStatus("store-1")).thenReturn(StoreStatus.ACTIVE);

        assertTrue(query.isStoreActive("merchant-1", "store-1"));
        assertFalse(query.isStoreActive("merchant-2", "store-1"));
    }

    @Test
    void currentMembershipRequiresWorkingAssignmentAndMatchingSubject() {
        MemberAssignment assignment = new MemberAssignment(
                MembershipDomain.MERCHANT, "assignment-1", "member-1", "subject-1",
                "MERCHANT_STAFF", "MERCHANT", "WORKING", Instant.now(), null, 3L);
        when(merchantAssignments.findWorkingMerchantAssignment("member-1", "merchant-1"))
                .thenReturn(Optional.of(assignment));
        when(members.findById("member-1")).thenReturn(Optional.of(
                new MembershipDto("member-1", "ACTIVE", Instant.now(), 7L)));

        var found = query.findCurrentMembership("subject-1", "member-1", "merchant-1");
        assertTrue(found.isPresent());
        assertEquals("MERCHANT_STAFF", found.get().membershipType());
        assertEquals(7L, found.get().membershipVersion());
        assertTrue(query.findCurrentMembership("subject-khac", "member-1", "merchant-1").isEmpty());
    }

    @Test
    void assignedAndActiveAcceptsMerchantAssignmentOnly() {
        when(storeBindings.findByStoreIdAndStatus("store-1", "ACTIVE"))
                .thenReturn(List.of(binding("merchant-1", "store-1")));
        when(stores.findStatus("store-1")).thenReturn(StoreStatus.ACTIVE);
        when(members.findById("member-1")).thenReturn(Optional.of(
                new MembershipDto("member-1", "ACTIVE", Instant.now(), 1L)));
        when(merchantAssignments.findWorkingMerchantAssignment("member-1", "merchant-1"))
                .thenReturn(Optional.of(new MemberAssignment(
                        MembershipDomain.MERCHANT, "assignment-1", "member-1", "subject-1",
                        "MERCHANT_STAFF", "MERCHANT", "WORKING", Instant.now(), null, 1L)));
        when(members.findById("member-2")).thenReturn(Optional.of(
                new MembershipDto("member-2", "ACTIVE", Instant.now(), 1L)));
        when(merchantAssignments.findWorkingMerchantAssignment("member-2", "merchant-1"))
                .thenReturn(Optional.empty());

        assertTrue(query.isStoreAssignedAndActive("member-1", "store-1"));
        assertFalse(query.isStoreAssignedAndActive("member-2", "store-1"));
    }
}
