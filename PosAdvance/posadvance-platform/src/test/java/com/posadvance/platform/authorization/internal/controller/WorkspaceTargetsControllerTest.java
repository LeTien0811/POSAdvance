package com.posadvance.platform.authorization.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** WC-03: ràng buộc workspace-targets theo nhánh quyền DEC-QA-11. */
class WorkspaceTargetsControllerTest {
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final MerchantQueryApi merchants = mock(MerchantQueryApi.class);
    private final StoreQueryApi stores = mock(StoreQueryApi.class);
    private final WorkspaceAccessApi workspace = mock(WorkspaceAccessApi.class);
    private final WorkspaceTargetsController controller =
            new WorkspaceTargetsController(actors, branches, merchants, stores, workspace);

    private CurrentActorContext actor(String scope, String merchantId, String storeId, String groupId) {
        return new CurrentActorContext(scope, "sub", "mem", merchantId, "STAFF",
                MembershipDomain.GROUP, storeId, null, null, 1L, null, null,
                "https://auth.test", "ACTIVE", "bind", 1L, groupId, "working", "role");
    }

    @Test
    void storeActorCallingMerchantTypeIsForbidden() {
        when(actors.current()).thenReturn(actor("STORE", "m1", "s1", null));
        var error = assertThrows(BusinessException.class,
                () -> controller.targets(null, null, "MERCHANT", "", 0, 20));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertEquals("WORKSPACE_TARGET_SCOPE_DENIED", error.getMessage());
    }

    @Test
    void systemActorIsForbiddenAndInvalidTypeIsBadRequest() {
        when(actors.current()).thenReturn(actor("SYSTEM", null, null, null));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> controller.targets(null, null, "STORE", "", 0, 20)).getStatus());
        when(actors.current()).thenReturn(actor("GROUP", null, null, "g1"));
        var error = assertThrows(BusinessException.class,
                () -> controller.targets(null, null, "PLANET", "", 0, 20));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertEquals("WORKSPACE_TARGET_TYPE_INVALID", error.getMessage());
    }

    @Test
    void groupStoreTargetsCarryMerchantAndExcludeInactiveMerchant() {
        when(actors.current()).thenReturn(actor("GROUP", null, null, "g1"));
        when(branches.findActiveMerchantIdsInGroup("g1")).thenReturn(List.of("m1", "m2"));
        when(merchants.findByIds(List.of("m1", "m2"))).thenReturn(Map.of(
                "m1", new MerchantSummaryDto("m1", "Doanh nghiệp Một", null, MerchantStatus.ACTIVE),
                "m2", new MerchantSummaryDto("m2", "Doanh nghiệp Hai", null, MerchantStatus.ACTIVE)));
        when(branches.findActiveStoreIdsInMerchant("m1")).thenReturn(List.of("s1"));
        when(branches.findActiveStoreIdsInMerchant("m2")).thenReturn(List.of());
        when(stores.findStoresByIds(List.of("s1"))).thenReturn(Map.of("s1",
                new StoreSummaryDto("s1", "Cửa hàng %_A", null, null, "PHYSICAL_STORE",
                        StoreStatus.ACTIVE, null, null, "Asia/Ho_Chi_Minh", null, 1L,
                        null, null, null, null)));
        when(stores.findStoresByIds(List.of())).thenReturn(Map.of());

        var page = controller.targets(null, null, "STORE", "%_", -3, 500);
        assertEquals(0, page.page());
        assertEquals(100, page.size());
        assertEquals(1, page.totalElements());
        assertEquals("m1", page.items().get(0).merchantId());
        assertEquals("Doanh nghiệp Một", page.items().get(0).merchantName());
    }

    @Test
    void merchantTargetsExcludeInactive() {
        when(actors.current()).thenReturn(actor("GROUP", null, null, "g1"));
        when(branches.findActiveMerchantIdsInGroup("g1")).thenReturn(List.of("m1", "m2"));
        when(merchants.findByIds(List.of("m1", "m2"))).thenReturn(Map.of(
                "m1", new MerchantSummaryDto("m1", "Một", null, MerchantStatus.ACTIVE),
                "m2", new MerchantSummaryDto("m2", "Hai", null, MerchantStatus.SUSPENDED)));
        var page = controller.targets(null, null, "MERCHANT", "", 0, 20);
        assertEquals(1, page.totalElements());
        assertEquals("m1", page.items().get(0).id());
    }
}
