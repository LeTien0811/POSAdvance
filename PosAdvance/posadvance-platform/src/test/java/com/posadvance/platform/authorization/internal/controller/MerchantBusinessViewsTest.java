package com.posadvance.platform.authorization.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Kiểm chứng WorkspaceViewController công bố View/Action vận hành từ
 * AuthorizationApi.
 */
class MerchantBusinessViewsTest {

        private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        private final AuthorizationApi authorization = mock(AuthorizationApi.class);
        private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
        private final WorkspaceAccessApi workspace = mock(WorkspaceAccessApi.class);
        private final StoreQueryApi stores = mock(StoreQueryApi.class);
        private final PermissionQueryApi permissionQuery = mock(PermissionQueryApi.class);
        private final WorkspaceViewController controller = new WorkspaceViewController(
                        actors, authorization, branches, workspace, stores, permissionQuery,
                        mock(com.posadvance.platform.group.api.GroupQueryApi.class),
                        mock(com.posadvance.platform.merchant.api.merchant.MerchantQueryApi.class),
                        mock(com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi.class));

        private static CurrentActorContext groupMerchantActor() {
                return new CurrentActorContext(
                                "GROUP", "sub-1", "mem-1", "merchant-1", "GROUP_OWNER",
                                MembershipDomain.GROUP, null, null, null, 1L,
                                null, null, "https://auth.test/realms/BanHangSo", "ACTIVE",
                                "bind-1", 1L, "group-1", "working-1", "role-group-owner");
        }

        @Test
        void publishesVerifiedBusinessViewsAndWithholdsStoreOnlyWhenStoreNotSelected() {
                var actor = groupMerchantActor();
                when(actors.current()).thenReturn(actor);
                when(branches.findActiveMerchantBranch("merchant-1"))
                                .thenReturn(Optional
                                                .of(new OrganizationBranchApi.Branch("group-1", "merchant-1", null)));
                when(workspace.visibleStoreIds(actor)).thenReturn(List.of("store-1"));
                when(branches.findActiveStoreBranch("store-1"))
                                .thenReturn(Optional.of(
                                                new OrganizationBranchApi.Branch("group-1", "merchant-1", "store-1")));
                when(stores.findStoresByIds(List.of("store-1"))).thenReturn(Map.of(
                                "store-1", new StoreSummaryDto("store-1", "Store 1", null, null, "PHYSICAL_STORE",
                                                StoreStatus.ACTIVE, null, null, "Asia/Ho_Chi_Minh", null, 1L, null,
                                                null, null, null)));

                when(permissionQuery.findOwnActivePermissions(actor)).thenReturn(List.of(
                                PermissionsResponse.builder().code("MERCHANT_OVERVIEW")
                                                .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build(),
                                PermissionsResponse.builder().code("PRODUCT_MANAGEMENT")
                                                .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build(),
                                PermissionsResponse.builder().code("ORDER_DIRECTORY")
                                                .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build(),
                                PermissionsResponse.builder().code("POS_OPERATION")
                                                .permissionScope(PermissionScope.STORE).status("ACTIVE").build()));

                when(authorization.author(any(), any(), any(), any(), eq("sub-1")))
                                .thenReturn(AuthorizationDecisionDto.deny("NOT_GRANTED"));
                when(authorization.author("MERCHANT_OVERVIEW", "MERCHANT", "merchant-1", null, "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.permit("merchant-1", "mem-1", "GROUP_OWNER"));
                when(authorization.author("PRODUCT_MANAGEMENT", "MERCHANT", "merchant-1", null, "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.permit("merchant-1", "mem-1", "GROUP_OWNER"));
                // Giả lập ORDER_DIRECTORY bị từ chối bởi policy (fail-closed dù có trong list)
                when(authorization.author("ORDER_DIRECTORY", "MERCHANT", "merchant-1", null, "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.deny("POLICY_DENIED"));

                var result = controller.resolve(null);
                var viewMap = result.views().stream().collect(java.util.stream.Collectors.toMap(
                                WorkspaceViewController.View::id, WorkspaceViewController.View::actions));

                assertTrue(viewMap.containsKey("MERCHANT_OVERVIEW"));
                assertTrue(viewMap.containsKey("PRODUCTS"));
                assertEquals(List.of("PRODUCT_MANAGEMENT"), viewMap.get("PRODUCTS"));
                assertFalse(viewMap.containsKey("ORDERS"));
                assertFalse(viewMap.containsKey("POS"));
        }

        @Test
        void publishesStoreScopedViewsWhenStoreSelectedAndAuthorized() {
                var actor = groupMerchantActor();
                when(actors.current()).thenReturn(actor);
                when(branches.findActiveStoreBranch("store-1"))
                                .thenReturn(Optional.of(
                                                new OrganizationBranchApi.Branch("group-1", "merchant-1", "store-1")));
                when(branches.findActiveMerchantBranch("merchant-1"))
                                .thenReturn(Optional
                                                .of(new OrganizationBranchApi.Branch("group-1", "merchant-1", null)));
                when(workspace.visibleStoreIds(actor)).thenReturn(List.of("store-1"));
                when(stores.findStoresByIds(List.of("store-1"))).thenReturn(Map.of(
                                "store-1", new StoreSummaryDto("store-1", "Store 1", null, null, "PHYSICAL_STORE",
                                                StoreStatus.ACTIVE, null, null, "Asia/Ho_Chi_Minh", null, 1L, null,
                                                null, null, null)));

                when(permissionQuery.findOwnActivePermissions(actor)).thenReturn(List.of(
                                PermissionsResponse.builder().code("STORE_OVERVIEW")
                                                .permissionScope(PermissionScope.STORE).status("ACTIVE").build(),
                                PermissionsResponse.builder().code("POS_OPERATION")
                                                .permissionScope(PermissionScope.STORE).status("ACTIVE").build(),
                                PermissionsResponse.builder().code("ORDER_PAYMENT_CONFIRM_OWN")
                                                .permissionScope(PermissionScope.STORE).status("ACTIVE").build(),
                                PermissionsResponse.builder().code("ORDER_PAYMENT_CONFIRM")
                                                .permissionScope(PermissionScope.STORE).status("ACTIVE").build(),
                                PermissionsResponse.builder().code("PRODUCT_CATALOG")
                                                .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build()));

                when(authorization.author(any(), any(), any(), any(), eq("sub-1")))
                                .thenReturn(AuthorizationDecisionDto.deny("NOT_GRANTED"));
                when(authorization.author("STORE_OVERVIEW", "STORE", "store-1", "store-1", "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.permit("merchant-1", "mem-1", "GROUP_OWNER"));
                when(authorization.author("POS_OPERATION", "STORE", "store-1", "store-1", "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.permit("merchant-1", "mem-1", "GROUP_OWNER"));
                when(authorization.author("ORDER_PAYMENT_CONFIRM_OWN", "STORE", "store-1", "store-1", "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.permit("merchant-1", "mem-1", "GROUP_OWNER"));
                when(authorization.author("ORDER_PAYMENT_CONFIRM", "STORE", "store-1", "store-1", "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.permit("merchant-1", "mem-1", "GROUP_OWNER"));
                when(authorization.author("PRODUCT_CATALOG", "MERCHANT", "merchant-1", "store-1", "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.permit("merchant-1", "mem-1", "GROUP_OWNER"));

                var result = controller.resolve("store-1");
                var viewMap = result.views().stream().collect(java.util.stream.Collectors.toMap(
                                WorkspaceViewController.View::id, WorkspaceViewController.View::actions));

                assertEquals("sub-1", result.subjectId());
                assertTrue(viewMap.containsKey("STORE_OVERVIEW"));
                assertTrue(viewMap.containsKey("POS"));
                assertEquals(List.of("POS_OPERATION", "ORDER_PAYMENT_CONFIRM", "ORDER_PAYMENT_CONFIRM_OWN"),
                                viewMap.get("POS"));
                assertTrue(viewMap.containsKey("PRODUCTS"));
                assertEquals(List.of("PRODUCT_CATALOG"), viewMap.get("PRODUCTS"));
        }

        @Test
        void pureGroupContextPublishesGroupScopedViewsAndBusinessAllowed() {
                // DEFECT-01/02: Group Owner ở Group Workspace thuần (merchantId null).
                var actor = new CurrentActorContext(
                                "GROUP", "sub-1", "mem-1", null, "GROUP_OWNER",
                                MembershipDomain.GROUP, null, null, null, 1L,
                                null, null, "https://auth.test/realms/BanHangSo", "ACTIVE",
                                "bind-1", 1L, "group-1", "working-1", "role-group-owner");
                when(actors.current()).thenReturn(actor);
                when(permissionQuery.findOwnActivePermissions(actor)).thenReturn(List.of(
                                PermissionsResponse.builder().code("MEMBERSHIP_DIRECTORY")
                                                .permissionScope(PermissionScope.GROUP).status("ACTIVE").build(),
                                PermissionsResponse.builder().code("MEMBERSHIP_INVITATION")
                                                .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build(),
                                PermissionsResponse.builder().code("POS_OPERATION")
                                                .permissionScope(PermissionScope.STORE).status("ACTIVE").build()));
                when(authorization.author(any(), any(), any(), any(), eq("sub-1")))
                                .thenReturn(AuthorizationDecisionDto.deny("NOT_GRANTED"));
                when(authorization.author("GROUP_DIRECTORY", "GROUP", "group-1", null, "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.permit(null, "mem-1", "GROUP_OWNER"));
                when(authorization.author("MEMBERSHIP_DIRECTORY", "GROUP", "group-1", null, "sub-1"))
                                .thenReturn(AuthorizationDecisionDto.permit(null, "mem-1", "GROUP_OWNER"));

                var result = controller.resolve(null);
                var viewMap = result.views().stream().collect(java.util.stream.Collectors.toMap(
                                WorkspaceViewController.View::id, WorkspaceViewController.View::actions));

                assertTrue(result.groupViewAllowed());
                assertTrue(viewMap.containsKey("GROUP_WORKSPACE"));
                assertEquals(List.of("MEMBERSHIP_DIRECTORY"), viewMap.get("STAFF"));
                // MERCHANT/STORE permission không công bố ngoài context hợp lệ.
                assertFalse(viewMap.getOrDefault("STAFF", List.of()).contains("MEMBERSHIP_INVITATION"));
                assertFalse(viewMap.containsKey("POS"));
        }

        @Test
        void groupActorWithoutGroupDirectoryIsNotBusinessAllowed() {
                var actor = new CurrentActorContext(
                                "GROUP", "sub-1", "mem-1", null, "GROUP_MEMBER",
                                MembershipDomain.GROUP, null, null, null, 1L,
                                null, null, "https://auth.test/realms/BanHangSo", "ACTIVE",
                                "bind-1", 1L, "group-1", "working-1", "role-group-member");
                when(actors.current()).thenReturn(actor);
                when(permissionQuery.findOwnActivePermissions(actor)).thenReturn(List.of());
                when(authorization.author(any(), any(), any(), any(), eq("sub-1")))
                                .thenReturn(AuthorizationDecisionDto.deny("NOT_GRANTED"));

                var result = controller.resolve(null);

                assertFalse(result.groupViewAllowed());
                assertTrue(result.views().isEmpty());
        }
}
