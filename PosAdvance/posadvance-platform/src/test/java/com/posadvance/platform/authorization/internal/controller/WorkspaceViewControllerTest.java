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
    private final WorkspaceViewController controller = new WorkspaceViewController(
            actors, authorization, branches, workspace, stores, permissionQuery,
            mock(com.posadvance.platform.group.api.GroupQueryApi.class),
            mock(com.posadvance.platform.merchant.api.merchant.MerchantQueryApi.class),
            mock(com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi.class));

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
    void catalogueExposesOnlyMachinePermissionsForMerchantAiViews() {
        assertEquals(List.of("machine.conversation.use", "machine.document.use"),
                ViewActionCatalogue.merchantAiPermissionViews().stream()
                        .map(ViewActionCatalogue.PermissionView::permission).toList());
    }
}
