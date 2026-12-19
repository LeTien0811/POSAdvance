package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.entity.RolePermissionsAssignment;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.audit.RoleAuditRepository;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.authorization.internal.repository.role.MerchantRoleAssignmentRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Cổng grant gián tiếp qua lời mời/gia hạn (Commit 3) + ma trận Commit 5:
 * lời mời GROUP tại tạo và chấp nhận, gia hạn không grandfather PROTECTED,
 * anti-enumeration ở detail/history/search.
 */
class InvitationRoleGrantClassificationTest {
    private final BusinessRoleRepository roles = mock(BusinessRoleRepository.class);
    private final PermissionRepository permissions = mock(PermissionRepository.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final GroupQueryApi groups = mock(GroupQueryApi.class);
    private final BusinessRoleQueryApiImpl queries = new BusinessRoleQueryApiImpl(
            roles, permissions, mock(RoleAuditRepository.class), actors,
            mock(MemberContextApi.class), mock(MemberQueryApi.class), authorization,
            mock(MerchantRoleAssignmentRepository.class), new RbacPolicy(), mock(EntityManager.class),
            branches, new CustomerRoleVisibility(branches), mock(MemberRoleImpactApi.class),
            groups, mock(MerchantQueryApi.class), mock(StoreQueryApi.class),
            mock(GroupCapabilityApi.class));
    // Owner đã xác minh phải khớp đúng tổ chức đích: GROUP_OWNER mang groupId
    // của Group cha, membershipType đơn thuần không đủ.
    private final CurrentActorContext owner = actor("MERCHANT", "owner", "merchant-1", null,
            "group-1", "GROUP_OWNER");
    private final CurrentActorContext manager = actor("MERCHANT", "manager", "merchant-1", null,
            null, "MERCHANT_STAFF");
    private final CurrentActorContext groupManager = actor("GROUP", "group-manager", null, null,
            "group-1", "GROUP_STAFF");
    private final CurrentActorContext groupOwner = actor("GROUP", "group-owner", null, null,
            "group-1", "GROUP_OWNER");
    private final CurrentActorContext otherGroupOwner = actor("GROUP", "other-owner", null, null,
            "group-2", "GROUP_OWNER");

    private CurrentActorContext actor(String scope, String membershipId, String merchantId,
            String storeId, String groupId, String membershipType) {
        return new CurrentActorContext(scope, "subject-" + membershipId, membershipId, merchantId,
                membershipType, null, storeId, null, null, null, "ma-1", null, null, null, null,
                null, groupId, "working-1", null);
    }

    @BeforeEach
    void configureActiveRole() {
        when(branches.findActiveMerchantBranch("merchant-1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", null)));
        when(groups.findById("group-1")).thenReturn(Optional.of(
                new com.posadvance.platform.group.api.GroupSummary("group-1", "Group", "Asia/Ho_Chi_Minh",
                        "ACTIVE", 1L)));
        var role = BusinessRoles.builder().roleId("role-1").code("PRESET_FIXTURE")
                .roleScope("MERCHANT").status("ACTIVE").version(1L).initialRole(true).ownerScope("SYSTEM").build();
        when(roles.findActiveForMerchant("role-1", "merchant-1", "group-1")).thenReturn(Optional.of(role));
    }

    private void grant(String classification) {
        grant(classification, PermissionScope.MERCHANT);
    }

    private void grant(String classification, PermissionScope scope) {
        var permission = Permissions.builder().permissionId("permission-1").code("FIXTURE_PERMISSION")
                .permissionScope(scope).grantClassification(classification)
                .status(RoleStatus.ACTIVE).build();
        when(permissions.findLinksForRole("role-1")).thenReturn(List.of(RolePermissionsAssignment.builder()
                .roleId("role-1").permissionId("permission-1").permission(permission).active(true).build()));
    }

    @Test
    void redelegableRoleRemainsAssignableWithinScope() {
        grant("REDELEGABLE");
        assertEquals("role-1", queries.inspectInvitationRole(manager, "role-1", "MERCHANT").roleId());
    }

    @Test
    void protectedPermissionRequiresVerifiedOwnerForIndirectGrant() {
        grant("PROTECTED");
        assertThrows(BusinessException.class, () -> queries.inspectInvitationRole(manager, "role-1", "MERCHANT"));
        assertEquals("role-1", queries.inspectInvitationRole(owner, "role-1", "MERCHANT").roleId());
    }

    @Test
    void unclassifiedAndNonHumanGrantsFailClosedEvenForOwner() {
        for (String classification : new String[]{null, "SERVICE_ONLY", "SYSTEM_ONLY"}) {
            grant(classification);
            assertThrows(BusinessException.class, () -> queries.inspectInvitationRole(owner, "role-1", "MERCHANT"));
        }
    }

    @Test
    void merchantInvitationCannotAssignGroupRole() {
        grant("REDELEGABLE");
        when(roles.findActiveForMerchant("role-1", "merchant-1", "group-1"))
                .thenReturn(Optional.of(BusinessRoles.builder().roleId("role-1").code("GROUP_FIXTURE")
                        .roleScope("GROUP").status("ACTIVE").version(1L).build()));
        assertThrows(BusinessException.class, () -> queries.inspectInvitationRole(owner, "role-1", "MERCHANT"));
    }

    @Test
    void ownerRoleCannotBeAssignedThroughInvitation() {
        grant("REDELEGABLE");
        when(roles.findActiveForMerchant("role-1", "merchant-1", "group-1"))
                .thenReturn(Optional.of(BusinessRoles.builder().roleId("role-1").code("GROUP_OWNER")
                        .roleScope("MERCHANT").status("ACTIVE").version(1L).build()));
        assertThrows(BusinessException.class, () -> queries.inspectInvitationRole(owner, "role-1", "MERCHANT"));
    }

    // ---- Lời mời GROUP: tạo và chấp nhận cùng một cổng classification ----

    private void stubGroupRole() {
        var role = BusinessRoles.builder().roleId("role-1").code("GROUP_FIXTURE")
                .roleScope("GROUP").status("ACTIVE").version(1L).initialRole(false)
                .ownerScope("GROUP").ownerId("group-1").build();
        when(roles.findActiveForMerchant("role-1", null, "group-1")).thenReturn(Optional.of(role));
    }

    @Test
    void groupInvitationProtectedRoleOnlyForVerifiedGroupOwner() {
        stubGroupRole();
        grant("PROTECTED", PermissionScope.BUSINESS);
        // Quản lý Group không phải Owner bị chặn ngay khi tạo lời mời.
        assertThrows(BusinessException.class,
                () -> queries.inspectInvitationRole(groupManager, "role-1", "GROUP"));
        assertEquals("role-1",
                queries.inspectInvitationRole(groupOwner, "role-1", "GROUP").roleId());
    }

    @Test
    void groupInvitationOwnerOfOtherGroupAndNonGroupRoleDenied() {
        stubGroupRole();
        grant("REDELEGABLE", PermissionScope.BUSINESS);
        // Owner của Group khác không mời được vào Group này: role pool
        // group-1 không nằm trong nhánh của actor group-2.
        when(roles.findActiveForMerchant("role-1", null, "group-2")).thenReturn(Optional.empty());
        assertThrows(BusinessException.class,
                () -> queries.inspectInvitationRole(otherGroupOwner, "role-1", "GROUP"));

        // Lời mời GROUP không gán role scope MERCHANT/STORE.
        when(roles.findActiveForMerchant("role-1", null, "group-1"))
                .thenReturn(Optional.of(BusinessRoles.builder().roleId("role-1")
                        .code("MERCHANT_FIXTURE").roleScope("MERCHANT").status("ACTIVE")
                        .version(1L).initialRole(false).ownerScope("GROUP").ownerId("group-1")
                        .build()));
        assertThrows(BusinessException.class,
                () -> queries.inspectInvitationRole(groupOwner, "role-1", "GROUP"));
    }

    @Test
    void groupInvitationAcceptRevalidatesClassification() {
        stubGroupRole();
        // Lúc tạo: REDELEGABLE, quản lý Group mời được và snapshot được ghi.
        grant("REDELEGABLE", PermissionScope.BUSINESS);
        var created = queries.inspectInvitationRole(groupManager, "role-1", "GROUP");
        assertEquals("role-1", created.roleId());

        // Trước khi chấp nhận, role được gắn thêm quyền PROTECTED: cổng
        // chấp nhận (issuer() -> validate() -> inspectInvitationRole) phải
        // chặn lại, không dùng snapshot cũ để lách trần.
        grant("PROTECTED", PermissionScope.BUSINESS);
        assertThrows(BusinessException.class,
                () -> queries.inspectInvitationRole(groupManager, "role-1", "GROUP"));
        assertEquals("role-1",
                queries.inspectInvitationRole(groupOwner, "role-1", "GROUP").roleId());
    }

    @Test
    void groupInvitationUnclassifiedFailsClosedEvenForGroupOwner() {
        stubGroupRole();
        for (String classification : new String[]{null, "SERVICE_ONLY", "SYSTEM_ONLY"}) {
            grant(classification, PermissionScope.BUSINESS);
            assertThrows(BusinessException.class,
                    () -> queries.inspectInvitationRole(groupOwner, "role-1", "GROUP"));
        }
    }

    // ---- Gia hạn giữ nguyên role: không grandfather PROTECTED ----

    private void stubLockableRole(String classification) {
        var role = BusinessRoles.builder().roleId("role-1").code("CUSTOM_FIXTURE")
                .roleScope("MERCHANT").status("ACTIVE").version(1L).initialRole(false)
                .ownerScope("GROUP").ownerId("group-1").build();
        when(roles.lockById("role-1")).thenReturn(Optional.of(role));
        var permission = Permissions.builder().permissionId("permission-1")
                .code("FIXTURE_PERMISSION").permissionScope(PermissionScope.MERCHANT)
                .grantClassification(classification).status(RoleStatus.ACTIVE).build();
        var link = RolePermissionsAssignment.builder().roleId("role-1")
                .permissionId("permission-1").permission(permission).active(true).build();
        when(permissions.findLinksForRole("role-1")).thenReturn(List.of(link));
        when(permissions.lockRolePermission("role-1", "permission-1"))
                .thenReturn(Optional.of(link));
        when(permissions.lockById("permission-1")).thenReturn(Optional.of(permission));
    }

    @Test
    void renewalKeepingProtectedRoleRequiresVerifiedOwnerNoGrandfather() {
        stubLockableRole("PROTECTED");
        // Quản lý lập gia hạn giữ nguyên role hiện hữu vẫn là grant kỳ mới.
        when(actors.current()).thenReturn(manager);
        assertThrows(BusinessException.class,
                () -> queries.lockRenewalRole("role-1", "staff-1", "MERCHANT", "merchant-1"));

        when(actors.current()).thenReturn(owner);
        assertEquals("role-1",
                queries.lockRenewalRole("role-1", "staff-1", "MERCHANT", "merchant-1").roleId());
    }

    @Test
    void renewalRedelegableRolePassesForManager() {
        stubLockableRole("REDELEGABLE");
        when(actors.current()).thenReturn(manager);
        assertEquals("role-1",
                queries.lockRenewalRole("role-1", "staff-1", "MERCHANT", "merchant-1").roleId());
    }

    @Test
    void assignableRoleGateMatchesRenewalClassification() {
        stubLockableRole("PROTECTED");
        AuthorizationDecisionDto decision = mock(AuthorizationDecisionDto.class);
        when(decision.isAllowed()).thenReturn(true);
        when(decision.membershipId()).thenReturn("manager");
        when(decision.merchantId()).thenReturn("merchant-1");
        when(authorization.author(eq("ROLE_ASSIGNMENT"), eq("ROLE"), eq("role-1"), any(),
                anyString())).thenReturn(decision);
        when(actors.current()).thenReturn(manager);
        assertThrows(BusinessException.class,
                () -> queries.lockAssignableRole("role-1", "staff-1", "MERCHANT", "merchant-1"));
    }

    // ---- Anti-enumeration đọc: detail/history/search ----

    @Test
    void detailAndHistoryHideForeignRoleAs404() {
        when(actors.current()).thenReturn(manager);
        when(roles.findVisible(eq("GROUP"), eq("group-1"), anyString(), anyList()))
                .thenReturn(Optional.empty());
        for (String roleId : List.of("role-foreign", "role-missing")) {
            BusinessException detail = assertThrows(BusinessException.class,
                    () -> queries.detail(roleId));
            assertEquals(HttpStatus.NOT_FOUND, detail.getStatus());
            assertEquals("ROLE_NOT_FOUND", detail.getMessage());

            BusinessException history = assertThrows(BusinessException.class,
                    () -> queries.history(roleId, PageRequest.of(0, 20)));
            assertEquals(HttpStatus.NOT_FOUND, history.getStatus());
            assertEquals("ROLE_NOT_FOUND", history.getMessage());
        }
    }

    @Test
    void searchScopeOutsideContextReturnsEmptyPageWithoutQuery() {
        when(actors.current()).thenReturn(manager);
        var page = queries.search(PageRequest.of(0, 20), null, null, "GROUP", null);
        assertTrue(page.isEmpty());
        verify(roles, never()).searchVisible(anyString(), anyString(), anyList(), any(), any(),
                any(), any(), any());
    }
}
