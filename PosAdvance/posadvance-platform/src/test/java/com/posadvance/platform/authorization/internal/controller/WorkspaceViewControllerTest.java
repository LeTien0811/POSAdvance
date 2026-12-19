package com.posadvance.platform.authorization.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.api.workspace.ViewActionCatalogue;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * AI Assistant readiness: View AI chỉ xuất hiện khi authorizer chính thức
 * cho phép permission machine.* tương ứng của actor nghiệp vụ.
 */
class WorkspaceViewControllerTest {
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final WorkspaceAccessApi workspace = mock(WorkspaceAccessApi.class);
    private final StoreQueryApi stores = mock(StoreQueryApi.class);
    private final PermissionQueryApi permissionQuery = mock(PermissionQueryApi.class);
    private final com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi roleQuery =
            mock(com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi.class);
    private final WorkspaceViewController controller = new WorkspaceViewController(
            actors, authorization, branches, workspace, stores, permissionQuery,
            mock(com.posadvance.platform.group.api.GroupQueryApi.class),
            mock(com.posadvance.platform.merchant.api.merchant.MerchantQueryApi.class),
            roleQuery);

    private void merchantActor() {
        when(actors.current()).thenReturn(
                new CurrentActorContext("MERCHANT", "actor", "member", "m1", "staff"));
        when(workspace.visibleStoreIds(any())).thenReturn(List.of());
        when(stores.findStoresByIds(any())).thenReturn(Map.of());
    }

    @Test
    void aiAssistantViewPublishedOnlyWhenAuthorizerAllowsMachinePermission() {
        merchantActor();
        when(authorization.author(eq("machine.conversation.use"), eq("MERCHANT"), eq("m1"), isNull(), eq("actor")))
                .thenReturn(AuthorizationDecisionDto.permit("m1", "member", "staff"));
        when(authorization.author(eq("machine.document.use"), eq("MERCHANT"), eq("m1"), isNull(), eq("actor")))
                .thenReturn(AuthorizationDecisionDto.deny("PERMISSION_DENIED"));

        var result = controller.resolve(null);

        assertTrue(result.views().stream().anyMatch(
                view -> view.id().equals("AI_ASSISTANT") && view.actions().equals(List.of("USE"))));
        assertTrue(result.views().stream().noneMatch(view -> view.id().equals("AI_DOCUMENTS")));
    }

    @Test
    void noAiViewWhenAuthorizerDeniesOrReturnsNothing() {
        merchantActor();
        when(authorization.author(any(), any(), any(), any(), any()))
                .thenReturn(AuthorizationDecisionDto.deny("PERMISSION_DENIED"));

        var result = controller.resolve(null);

        assertTrue(result.views().stream().noneMatch(
                view -> view.id().equals("AI_ASSISTANT") || view.id().equals("AI_DOCUMENTS")));
    }

    @Test
    void workingContextPresentAndBreadcrumbFallsBackToId() {
        merchantActor();
        when(authorization.author(any(), any(), any(), any(), any()))
                .thenReturn(AuthorizationDecisionDto.deny("PERMISSION_DENIED"));
        when(permissionQuery.findOwnActivePermissions(any())).thenReturn(List.of(
                com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse.builder()
                        .code("MEMBER_MANAGE").status("ACTIVE").build()));
        var result = controller.resolve(null);
        assertEquals("m1", result.merchantId());
        assertTrue(result.workingContext() != null);
        assertTrue(result.workingContext().permissions().contains("MEMBER_READ"));
        assertEquals(1, result.workingContext().breadcrumb().size());
        assertEquals("m1", result.workingContext().breadcrumb().get(0).name());
    }

    @Test
    void groupOwnerAtChildStoreKeepsStoreAndMerchantMenus() {
        // WC-03: GROUP_OWNER (merchantId gốc null) gửi header STORE con:
        // views đánh giá tại đích, decision mang merchantId đích vẫn được
        // chấp nhận, không mất menu Store/Merchant; view cấp Group không
        // công bố thừa nhưng groupViewAllowed vẫn true để quay lên.
        when(actors.current()).thenReturn(new CurrentActorContext("GROUP", "actor", "member",
                null, "GROUP_OWNER", null, null, null, null, null, null, null, null, null,
                null, null, "g1", "working", "role"));
        when(branches.findActiveStoreBranch("s1")).thenReturn(java.util.Optional.of(
                new OrganizationBranchApi.Branch("g1", "m1", "s1")));
        when(workspace.visibleStoreIds(any())).thenReturn(List.of("s1"));
        when(stores.findStoresByIds(any())).thenReturn(Map.of());
        when(authorization.author(any(), any(), any(), any(), any()))
                .thenReturn(AuthorizationDecisionDto.permit("m1", "member", "GROUP_OWNER"));
        when(permissionQuery.findOwnActivePermissions(any())).thenReturn(List.of(
                com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse.builder()
                        .code("PRODUCT_CATALOG").status("ACTIVE")
                        .permissionScope(com.posadvance.platform.authorization.api.permission.PermissionScope.BUSINESS)
                        .build(),
                com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse.builder()
                        .code("MEMBER_ROLE_MANAGE").status("ACTIVE")
                        .permissionScope(com.posadvance.platform.authorization.api.permission.PermissionScope.BUSINESS)
                        .build()));

        var result = controller.resolve(null, "STORE", "s1");

        assertEquals("STORE", result.workingContext().contextType());
        assertEquals("m1", result.workingContext().merchantId());
        assertEquals(3, result.workingContext().breadcrumb().size());
        assertTrue(result.groupViewAllowed());
        assertTrue(result.views().stream().anyMatch(view -> view.id().equals("STORE_OVERVIEW")));
        assertTrue(result.views().stream().anyMatch(view -> view.id().equals("PRODUCTS")));
        assertTrue(result.views().stream().noneMatch(view -> view.id().equals("GROUP_WORKSPACE")));
        // Quyền BUSINESS quản lý role phải còn ở context STORE để FE hiện
        // nút Sao chép role mẫu (canManage), kèm READ suy ra từ MANAGE.
        assertTrue(result.workingContext().permissions().contains("MEMBER_ROLE_MANAGE"));
        assertTrue(result.workingContext().permissions().contains("MEMBER_ROLE_READ"));
    }

    @Test
    void groupOwnerAtGroupContextKeepsManagementMenus() {
        // Chọn workspace GROUP (chưa chọn Merchant con): quyền quản trị scope
        // MERCHANT/BUSINESS phải được công bố qua view + WorkingContext, nếu
        // không sidebar GROUP trống. Quyền scope STORE không công bố ở GROUP.
        when(actors.current()).thenReturn(new CurrentActorContext("GROUP", "actor", "member",
                null, "GROUP_OWNER", null, null, null, null, null, null, null, null, null,
                null, null, "g1", "working", "role"));
        when(authorization.author(any(), eq("GROUP"), eq("g1"), isNull(), eq("actor")))
                .thenReturn(AuthorizationDecisionDto.permit(null, "member", "GROUP_OWNER"));
        when(permissionQuery.findOwnActivePermissions(any())).thenReturn(List.of(
                com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse.builder()
                        .code("GROUP_DIRECTORY").status("ACTIVE")
                        .permissionScope(com.posadvance.platform.authorization.api.permission.PermissionScope.GROUP)
                        .build(),
                com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse.builder()
                        .code("PRODUCT_CATALOG").status("ACTIVE")
                        .permissionScope(com.posadvance.platform.authorization.api.permission.PermissionScope.MERCHANT)
                        .build(),
                com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse.builder()
                        .code("ORDER_READ_STORE").status("ACTIVE")
                        .permissionScope(com.posadvance.platform.authorization.api.permission.PermissionScope.STORE)
                        .build()));

        var result = controller.resolve(null, "GROUP", "g1");

        assertEquals("GROUP", result.workingContext().contextType());
        assertTrue(result.groupViewAllowed());
        assertTrue(result.views().stream().anyMatch(view -> view.id().equals("GROUP_WORKSPACE")));
        assertTrue(result.views().stream().anyMatch(view -> view.id().equals("PRODUCTS")
                && view.actions().contains("PRODUCT_CATALOG")));
        assertTrue(result.views().stream().noneMatch(view -> view.id().equals("ORDERS")));
        assertTrue(result.workingContext().permissions().contains("PRODUCT_CATALOG"));
        assertTrue(result.workingContext().permissions().stream()
                .noneMatch(code -> code.equals("ORDER_READ_STORE")));
    }

    @Test
    void catalogueExposesOnlyMachinePermissionsForMerchantAiViews() {
        assertEquals(List.of("machine.conversation.use", "machine.document.use"),
                ViewActionCatalogue.merchantAiPermissionViews().stream()
                        .map(ViewActionCatalogue.PermissionView::permission).toList());
    }

    @Test
    void systemActorViewsDoNotCallBusinessRoleQuery() {
        // Actor SYSTEM không có merchant/group: ownRoleCodes() qua
        // MemberContext nghiệp vụ ném USER_CONTEXT_NOT_FOUND, nên nhánh
        // SYSTEM không được gọi BusinessRoleQueryApi.
        when(actors.current()).thenReturn(new CurrentActorContext("SYSTEM", "actor", "member",
                null, "SYSTEM_ADMIN", com.posadvance.platform.common.context.MembershipDomain.SYSTEM,
                null, null, null, null, null, null, null, null, null, null, null, null, null));
        when(permissionQuery.findOwnActivePermissions(any())).thenReturn(List.of(
                com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse.builder()
                        .code("SYSTEM_MEMBER_MANAGE").status("ACTIVE").build()));
        when(roleQuery.findOwnActiveRole()).thenThrow(new com.posadvance.platform.common.exception.BusinessException(
                "USER_CONTEXT_NOT_FOUND", org.springframework.http.HttpStatus.FORBIDDEN));

        var result = controller.resolve(null);

        assertEquals("SYSTEM", result.membershipScope());
        assertEquals("SYSTEM", result.workingContext().contextType());
        assertTrue(result.workingContext().permissions().contains("SYSTEM_MEMBER_READ"));
        assertTrue(result.workingContext().roleCodes().isEmpty());
    }
}
