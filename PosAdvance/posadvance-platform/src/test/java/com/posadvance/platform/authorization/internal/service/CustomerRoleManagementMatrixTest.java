package com.posadvance.platform.authorization.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.dto.permission.PermissionRequest;
import com.posadvance.platform.authorization.api.dto.role.CreateBusinessRoleRequest;
import com.posadvance.platform.authorization.api.dto.role.UpdateBusinessRoleRequest;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.entity.MerchantRolesAssignment;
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
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi;
import com.posadvance.platform.membership.api.working.MemberWorkingWriteApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import jakarta.persistence.EntityManager;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

/**
 * Commit 5 — ma trận kiểm chứng ghi role Customer (Option A stewardship):
 * cô lập Store/Merchant trong pool Group, anti-enumeration 404, đường vòng
 * ROLE_MANAGEMENT cũ, kích hoạt lại PROTECTED, bảo toàn link INACTIVE,
 * trùng mã/va chạm sửa đồng thời 409, ngừng dùng kèm dependency và
 * transferMerchantRolesToGroup khi Merchant nâng cấp vào Group.
 *
 * <p>Merchant m1/m2 thuộc Group g1 (Store s1/s2 của m1); Merchant m9 độc lập.
 * Chỉ mock biên module; CustomerRoleVisibility + RbacPolicy dùng bản thật.
 */
class CustomerRoleManagementMatrixTest {

    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final BusinessRoleRepository roles = mock(BusinessRoleRepository.class);
    private final MerchantRoleAssignmentRepository merchantRoles =
            mock(MerchantRoleAssignmentRepository.class);
    private final PermissionRepository permissions = mock(PermissionRepository.class);
    private final RoleAuditRepository audits = mock(RoleAuditRepository.class);
    private final MemberContextApi memberContext = mock(MemberContextApi.class);
    private final MemberRoleImpactApi roleImpact = mock(MemberRoleImpactApi.class);
    private final MemberWorkingWriteApi workingWriter = mock(MemberWorkingWriteApi.class);
    private final NativeIdentityFenceApi identityFence = mock(NativeIdentityFenceApi.class);
    private final MerchantQueryApi merchants = mock(MerchantQueryApi.class);
    private final MerchantStoreAssignmentApi bindings = mock(MerchantStoreAssignmentApi.class);
    private final StoreQueryApi stores = mock(StoreQueryApi.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final GroupQueryApi groups = mock(GroupQueryApi.class);
    private final GroupWriteApi groupWriter = mock(GroupWriteApi.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final GroupCapabilityApi capabilities = mock(GroupCapabilityApi.class);

    private final AtomicReference<CurrentActorContext> current = new AtomicReference<>();
    private final Set<String> allowedCodes = new HashSet<>(Set.of("MEMBER_ROLE_MANAGE"));

    private final BusinessRoleManagementService service = new BusinessRoleManagementService(
            actors, authorization, roles, merchantRoles, permissions, audits, new RbacPolicy(),
            memberContext, roleImpact, workingWriter, identityFence, merchants, bindings, stores,
            entityManager, new ObjectMapper(), groups, groupWriter, branches, capabilities,
            new CustomerRoleVisibility(branches));

    @BeforeEach
    void setUp() {
        when(actors.current()).thenAnswer(invocation -> current.get());
        when(authorization.lockAndAuthorize(anyString(), any(), anyString()))
                .thenAnswer(invocation -> {
                    String action = invocation.getArgument(0);
                    AuthorizationDecisionDto decision = mock(AuthorizationDecisionDto.class);
                    when(decision.isAllowed()).thenReturn(allowedCodes.contains(action));
                    when(decision.membershipId()).thenReturn(current.get().membershipId());
                    when(decision.merchantId()).thenReturn(current.get().merchantId());
                    return decision;
                });
        when(identityFence.withinUsers(anyList(), any()))
                .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get());
        when(branches.findActiveMerchantBranch(anyString())).thenAnswer(invocation -> {
            String merchantId = invocation.getArgument(0);
            return Optional.of(new OrganizationBranchApi.Branch(
                    "m9".equals(merchantId) ? null : "g1", merchantId, null));
        });
        when(branches.findActiveStoreBranch(anyString())).thenAnswer(invocation ->
                Optional.of(new OrganizationBranchApi.Branch("g1", "m1", invocation.getArgument(0))));
        when(groups.lockById(anyString()))
                .thenReturn(new GroupSummary("g1", "Group 1", "Asia/Ho_Chi_Minh", "ACTIVE", 1L));
        when(memberContext.findOwnActiveRoleId(any())).thenReturn(Optional.empty());
        when(capabilities.selectedCapabilities(any())).thenReturn(Set.of());
        when(roleImpact.currentWorkingRoleUses(anyString())).thenReturn(List.of());
        when(roleImpact.countRetirementDependencies(anyString()))
                .thenReturn(new MemberRoleImpactApi.Dependencies(0, 0, 0, 0));
    }

    private CurrentActorContext actor(String scope, String merchantId, String storeId,
            String groupId, String membershipType) {
        var actor = new CurrentActorContext(scope, "subject-" + scope, "member-" + scope, merchantId,
                membershipType, null, storeId, null, null, null, "ma-1", null, null, null, null,
                null, groupId, "working-1", null);
        current.set(actor);
        return actor;
    }

    private CurrentActorContext storeActor(String storeId) {
        return actor("STORE", "m1", storeId, null, "STAFF");
    }

    private CurrentActorContext merchantActor(String merchantId, String membershipType) {
        return actor("MERCHANT", merchantId, null, null, membershipType);
    }

    private BusinessRoles role(String roleId, String createdScope, String createdSpaceId) {
        return role(roleId, "STORE", "GROUP", "g1", createdScope, createdSpaceId, "ACTIVE", 3L);
    }

    private BusinessRoles role(String roleId, String roleScope, String ownerScope, String ownerId,
            String createdScope, String createdSpaceId, String status, long version) {
        return BusinessRoles.builder().roleId(roleId).code("ROLE_" + roleId).name("Role " + roleId)
                .description("Mô tả").roleScope(roleScope).initialRole(false)
                .ownerScope(ownerScope).ownerId(ownerId)
                .createdScope(createdScope).createdSpaceId(createdSpaceId)
                .status(status).version(version).build();
    }

    private Permissions permission(String permissionId, String code, PermissionScope scope,
            String classification, RoleStatus status) {
        return Permissions.builder().permissionId(permissionId).code(code).resource("STAFF")
                .action("READ").permissionScope(scope).grantClassification(classification)
                .delegable("REDELEGABLE".equals(classification)).status(status).version(0L).build();
    }

    private Permissions redelegable() {
        return permission("perm-read", "STAFF_READ", PermissionScope.STORE, "REDELEGABLE",
                RoleStatus.ACTIVE);
    }

    private void stubRole(BusinessRoles role, Permissions... linked) {
        when(roles.findById(role.getRoleId())).thenReturn(Optional.of(role));
        when(roles.lockById(role.getRoleId())).thenReturn(Optional.of(role));
        var links = new java.util.ArrayList<RolePermissionsAssignment>();
        for (Permissions permission : linked) {
            var link = RolePermissionsAssignment.builder().roleId(role.getRoleId())
                    .permissionId(permission.getPermissionId()).permission(permission)
                    .active(true).build();
            links.add(link);
            when(permissions.lockRolePermission(role.getRoleId(), permission.getPermissionId()))
                    .thenReturn(Optional.of(link));
            when(permissions.lockById(permission.getPermissionId()))
                    .thenReturn(Optional.of(permission));
        }
        when(permissions.findLinksForRole(role.getRoleId())).thenReturn(links);
    }

    private UpdateBusinessRoleRequest updateRequest(long version, String... permissionIds) {
        return UpdateBusinessRoleRequest.builder().version(version).name("Tên mới")
                .description("Mô tả mới")
                .permissionCodes(java.util.Arrays.stream(permissionIds)
                        .map(id -> PermissionRequest.builder().permissionId(id).build()).toList())
                .build();
    }

    // ---- Option A: cô lập Store/Merchant, stewardship fail-closed ----

    @Test
    void storeEditsOnlyRoleItCreatedInGroupPool() {
        storeActor("s1");
        BusinessRoles own = role("r-own", "STORE", "s1");
        stubRole(own, redelegable());
        var updated = service.updateBusinessRole("m1", "r-own", updateRequest(3L, "perm-read"));
        assertTrue(updated.isUpdatedInPlace());
        assertEquals("Tên mới", own.getName());

        BusinessRoles sibling = role("r-sibling", "STORE", "s2");
        stubRole(sibling, redelegable());
        BusinessException denied = assertThrows(BusinessException.class,
                () -> service.updateBusinessRole("m1", "r-sibling", updateRequest(3L, "perm-read")));
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());
        assertEquals("ROLE_STEWARDSHIP_DENIED", denied.getMessage());
        assertEquals("Role r-sibling", sibling.getName());
    }

    @Test
    void merchantInGroupCannotEditSharedGroupPoolRoleButGroupContextCan() {
        BusinessRoles shared = role("r-shared", "GROUP", "g1");
        stubRole(shared, redelegable());

        merchantActor("m1", "STAFF");
        BusinessException denied = assertThrows(BusinessException.class,
                () -> service.updateBusinessRole("m1", "r-shared", updateRequest(3L, "perm-read")));
        assertEquals("ROLE_STEWARDSHIP_DENIED", denied.getMessage());

        // Cùng role, chuyển lên context sở hữu pool thì sửa được.
        actor("GROUP", null, null, "g1", "STAFF");
        var updated = service.updateBusinessRole(null, "r-shared", updateRequest(3L, "perm-read"));
        assertTrue(updated.isUpdatedInPlace());
    }

    @Test
    void merchantEditsOwnCreatedRoleAndRetireOfSharedRoleIsStewardshipDenied() {
        merchantActor("m1", "STAFF");
        BusinessRoles own = role("r-mine", "MERCHANT", "m1");
        stubRole(own, redelegable());
        assertTrue(service.updateBusinessRole("m1", "r-mine", updateRequest(3L, "perm-read"))
                .isUpdatedInPlace());

        BusinessRoles shared = role("r-shared", "GROUP", "g1");
        stubRole(shared, redelegable());
        BusinessException denied = assertThrows(BusinessException.class,
                () -> service.changeStatus("r-shared", 3L, RoleStatus.INACTIVE, null));
        assertEquals("ROLE_STEWARDSHIP_DENIED", denied.getMessage());
        assertEquals("ACTIVE", shared.getStatus());
    }

    // ---- Anti-enumeration: ngoài nhánh và không tồn tại cùng 404 ----

    @Test
    void updateAndChangeStatusHideOtherPoolRoleAs404LikeNonexistent() {
        merchantActor("m1", "STAFF");
        BusinessRoles foreign = role("r-foreign", "STORE", "GROUP", "g2", "GROUP", "g2",
                "ACTIVE", 3L);
        stubRole(foreign, redelegable());
        when(roles.findById("r-missing")).thenReturn(Optional.empty());

        for (String roleId : List.of("r-foreign", "r-missing")) {
            BusinessException update = assertThrows(BusinessException.class,
                    () -> service.updateBusinessRole("m1", roleId, updateRequest(3L, "perm-read")));
            assertEquals(HttpStatus.NOT_FOUND, update.getStatus());
            assertEquals("ROLE_NOT_FOUND", update.getMessage());

            BusinessException status = assertThrows(BusinessException.class,
                    () -> service.changeStatus(roleId, 3L, RoleStatus.INACTIVE, null));
            assertEquals(HttpStatus.NOT_FOUND, status.getStatus());
            assertEquals("ROLE_NOT_FOUND", status.getMessage());
        }
    }

    // ---- Đường vòng ROLE_MANAGEMENT cũ không lách PROTECTED ----

    private CreateBusinessRoleRequest createRequest(String code, String permissionId) {
        return CreateBusinessRoleRequest.builder().code(code).name("Role mới")
                .description("Mô tả").roleScope("STORE")
                .permissionCodes(List.of(
                        PermissionRequest.builder().permissionId(permissionId).build()))
                .build();
    }

    @Test
    void legacyRoleManagementHolderCannotGrantRoleManagementOrMemberRoleManage() {
        merchantActor("m1", "STAFF");
        // Chỉ có mã cũ trong giai đoạn chuyển đổi, không có MEMBER_ROLE_MANAGE.
        allowedCodes.clear();
        allowedCodes.add("ROLE_MANAGEMENT");
        when(roles.existsByCode(anyString())).thenReturn(false);

        // ROLE_MANAGEMENT chưa phân loại (NULL, V5_113) và MEMBER_ROLE_MANAGE
        // PROTECTED đều ngoài trần của non-Owner: không tự cấp quyền quản lý role.
        var legacy = permission("perm-legacy", "ROLE_MANAGEMENT", PermissionScope.BUSINESS,
                null, RoleStatus.ACTIVE);
        when(permissions.lockById("perm-legacy")).thenReturn(Optional.of(legacy));
        BusinessException legacyDenied = assertThrows(BusinessException.class,
                () -> service.create(createRequest("QUAN_LY_1", "perm-legacy")));
        assertEquals(HttpStatus.FORBIDDEN, legacyDenied.getStatus());

        var manage = permission("perm-manage", "MEMBER_ROLE_MANAGE", PermissionScope.BUSINESS,
                "PROTECTED", RoleStatus.ACTIVE);
        when(permissions.lockById("perm-manage")).thenReturn(Optional.of(manage));
        assertThrows(BusinessException.class,
                () -> service.create(createRequest("QUAN_LY_2", "perm-manage")));

        // Mã cũ vẫn dùng được cho grant REDELEGABLE trong chuyển đổi.
        Permissions read = redelegable();
        when(permissions.lockById("perm-read")).thenReturn(Optional.of(read));
        when(roles.saveAndFlush(any())).thenAnswer(invocation -> {
            BusinessRoles saved = invocation.getArgument(0);
            saved.setRoleId("r-new");
            saved.setVersion(0L);
            return saved;
        });
        var created = service.create(createRequest("THU_NGAN_SANG", "perm-read"));
        assertEquals("r-new", created.getRoleId());
        assertEquals("MERCHANT", created.getCreatedScope());
        assertEquals("m1", created.getCreatedSpaceId());
        assertEquals("GROUP", created.getOwnerScope());
        assertEquals("g1", created.getOwnerId());
    }

    @Test
    void verifiedOwnerOfSameOrganizationCanGrantProtected() {
        merchantActor("m1", "MERCHANT_OWNER");
        when(roles.existsByCode(anyString())).thenReturn(false);
        var manage = permission("perm-manage", "MEMBER_ROLE_MANAGE", PermissionScope.BUSINESS,
                "PROTECTED", RoleStatus.ACTIVE);
        when(permissions.lockById("perm-manage")).thenReturn(Optional.of(manage));
        when(roles.saveAndFlush(any())).thenAnswer(invocation -> {
            BusinessRoles saved = invocation.getArgument(0);
            saved.setRoleId("r-owner-made");
            saved.setVersion(0L);
            return saved;
        });
        assertEquals("r-owner-made",
                service.create(createRequest("QUAN_LY_CHU", "perm-manage")).getRoleId());
    }

    // ---- Kích hoạt lại PROTECTED + bảo toàn INACTIVE ----

    @Test
    void reactivateProtectedRoleBlockedForNonOwnerAllowedForOwner() {
        BusinessRoles inactive = role("r-off", "STORE", "GROUP", "g1", "MERCHANT", "m1",
                "INACTIVE", 3L);
        var manage = permission("perm-manage", "MEMBER_ROLE_MANAGE", PermissionScope.BUSINESS,
                "PROTECTED", RoleStatus.ACTIVE);
        stubRole(inactive, redelegable(), manage);

        merchantActor("m1", "STAFF");
        BusinessException denied = assertThrows(BusinessException.class,
                () -> service.changeStatus("r-off", 3L, RoleStatus.ACTIVE, null));
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());
        assertEquals("ROLE_PERMISSION_NOT_DELEGABLE", denied.getMessage());
        assertEquals("INACTIVE", inactive.getStatus());

        merchantActor("m1", "MERCHANT_OWNER");
        var reactivated = service.changeStatus("r-off", 3L, RoleStatus.ACTIVE, null);
        assertEquals(RoleStatus.ACTIVE, reactivated.getStatus());
        assertEquals("ACTIVE", inactive.getStatus());
    }

    @Test
    void reactivatePreservesInactivePermissionLinkWithoutBlocking() {
        merchantActor("m1", "STAFF");
        BusinessRoles inactive = role("r-off", "STORE", "GROUP", "g1", "MERCHANT", "m1",
                "INACTIVE", 3L);
        var dead = permission("perm-dead", "LEGACY_READ", PermissionScope.STORE, "REDELEGABLE",
                RoleStatus.INACTIVE);
        stubRole(inactive, redelegable(), dead);

        var reactivated = service.changeStatus("r-off", 3L, RoleStatus.ACTIVE, null);
        assertEquals(RoleStatus.ACTIVE, reactivated.getStatus());
        // Link INACTIVE không bị gỡ trong đường kích hoạt lại.
        verify(permissions, never()).delete(any());
    }

    @Test
    void metadataEditPreservesInactiveAndProtectedLinksWithoutCopy() {
        merchantActor("m1", "STAFF");
        BusinessRoles role = role("r-keep", "MERCHANT", "m1");
        var dead = permission("perm-dead", "LEGACY_READ", PermissionScope.STORE, "REDELEGABLE",
                RoleStatus.INACTIVE);
        var manage = permission("perm-manage", "MEMBER_ROLE_MANAGE", PermissionScope.BUSINESS,
                "PROTECTED", RoleStatus.ACTIVE);
        stubRole(role, redelegable(), dead, manage);

        // Form chỉ nạp permission sửa được; link bảo toàn vắng mặt trong
        // request không bị coi là đổi tập quyền, không sinh bản sao.
        var updated = service.updateBusinessRole("m1", "r-keep", updateRequest(3L, "perm-read"));
        assertTrue(updated.isUpdatedInPlace());
        assertFalse(updated.isCopiedToNewRole());
        assertEquals("r-keep", updated.getRoleId());
        assertEquals(3, updated.getPermissions().size());
        verify(roles, never()).saveAndFlush(any());
    }

    // ---- Đồng thời: trùng mã và sửa cùng lúc đều 409, không 500 ----

    @Test
    void duplicateCodeRaceAtFlushIs409Not500() {
        merchantActor("m1", "STAFF");
        when(roles.existsByCode(anyString())).thenReturn(false);
        Permissions read = redelegable();
        when(permissions.lockById("perm-read")).thenReturn(Optional.of(read));
        // Request song song đã chèn mã trước; unique constraint va lúc flush.
        when(roles.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("unique code"));
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> service.create(createRequest("TRUNG_MA", "perm-read")));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatus());
        assertEquals("ROLE_CODE_ALREADY_EXISTS", conflict.getMessage());

        when(roles.existsByCode("TRUNG_MA")).thenReturn(true);
        BusinessException preChecked = assertThrows(BusinessException.class,
                () -> service.create(createRequest("TRUNG_MA", "perm-read")));
        assertEquals(HttpStatus.CONFLICT, preChecked.getStatus());
        assertEquals("ROLE_CODE_ALREADY_EXISTS", preChecked.getMessage());
    }

    @Test
    void concurrentEditSecondWriterGetsVersionConflict409() {
        merchantActor("m1", "STAFF");
        BusinessRoles role = role("r-edit", "MERCHANT", "m1");
        stubRole(role, redelegable());

        var first = service.updateBusinessRole("m1", "r-edit", updateRequest(3L, "perm-read"));
        assertTrue(first.isUpdatedInPlace());
        // JPA @Version tăng sau flush của người lưu đầu; người thứ hai giữ
        // expectedVersion cũ phải nhận 409 thay vì ghi đè.
        role.setVersion(4L);
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> service.updateBusinessRole("m1", "r-edit", updateRequest(3L, "perm-read")));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatus());
        assertEquals("ROLE_VERSION_CONFLICT", conflict.getMessage());
    }

    // ---- Ngừng dùng: dependency, holder ngoài context, thay thế ----

    @Test
    void retireWithNoDependenciesSucceeds() {
        merchantActor("m1", "STAFF");
        BusinessRoles role = role("r-free", "MERCHANT", "m1");
        stubRole(role, redelegable());
        var retired = service.changeStatus("r-free", 3L, RoleStatus.INACTIVE, null);
        assertEquals(RoleStatus.INACTIVE, retired.getStatus());
        assertEquals("INACTIVE", role.getStatus());
    }

    @Test
    void retireBlockedByInvitationRenewalLegacyDependenciesWithBreakdown() {
        merchantActor("m1", "STAFF");
        BusinessRoles role = role("r-deps", "MERCHANT", "m1");
        stubRole(role, redelegable());
        when(roleImpact.countRetirementDependencies("r-deps"))
                .thenReturn(new MemberRoleImpactApi.Dependencies(0, 1, 1, 1));

        BusinessException conflict = assertThrows(BusinessException.class,
                () -> service.changeStatus("r-deps", 3L, RoleStatus.INACTIVE, null));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatus());
        assertEquals("ROLE_RETIREMENT_DEPENDENCIES_EXIST", conflict.getMessage());
        assertEquals(1L, conflict.getDetails().get("invitations"));
        assertEquals(1L, conflict.getDetails().get("renewals"));
        assertEquals(1L, conflict.getDetails().get("legacyLinks"));
        assertEquals("ACTIVE", role.getStatus());
    }

    @Test
    void retireWithHoldersRequiresReplacementAndOutsideContextHolderBlocks() {
        merchantActor("m1", "STAFF");
        BusinessRoles role = role("r-held", "MERCHANT", "m1");
        stubRole(role, redelegable());
        var useInContext = new MemberRoleImpactApi.WorkingRoleUse("w1", "subject-a",
                "MERCHANT", "m1");
        when(roleImpact.currentWorkingRoleUses("r-held")).thenReturn(List.of(useInContext));
        when(roleImpact.countRetirementDependencies("r-held"))
                .thenReturn(new MemberRoleImpactApi.Dependencies(1, 0, 0, 0));

        BusinessException required = assertThrows(BusinessException.class,
                () -> service.changeStatus("r-held", 3L, RoleStatus.INACTIVE, null));
        assertEquals("ROLE_RETIREMENT_REPLACEMENT_REQUIRED", required.getMessage());

        // Holder ở Merchant khác cùng pool: context Merchant không được
        // chuyển người của nhánh khác, phải lên cấp sở hữu pool.
        var useOutside = new MemberRoleImpactApi.WorkingRoleUse("w2", "subject-b",
                "MERCHANT", "m2");
        when(roleImpact.currentWorkingRoleUses("r-held")).thenReturn(List.of(useOutside));
        BusinessRoles replacement = role("r-repl", "MERCHANT", "m1");
        stubRole(replacement, redelegable());
        BusinessException outside = assertThrows(BusinessException.class,
                () -> service.changeStatus("r-held", 3L, RoleStatus.INACTIVE, "r-repl"));
        assertEquals("ROLE_RETIREMENT_DEPENDENCIES_EXIST", outside.getMessage());
        assertEquals(1L, outside.getDetails().get("outsideContextWorking"));
        verify(workingWriter, never()).replaceRetiredRoles(anyList(), anyString(), anyString());
        assertEquals("ACTIVE", role.getStatus());
    }

    @Test
    void retireWithReplacementMovesInContextHoldersOnly() {
        merchantActor("m1", "STAFF");
        BusinessRoles role = role("r-held", "MERCHANT", "m1");
        stubRole(role, redelegable());
        BusinessRoles replacement = role("r-repl", "MERCHANT", "m1");
        stubRole(replacement, redelegable());
        var use = new MemberRoleImpactApi.WorkingRoleUse("w1", "subject-a", "MERCHANT", "m1");
        when(roleImpact.currentWorkingRoleUses("r-held")).thenReturn(List.of(use));
        when(roleImpact.countRetirementDependencies("r-held")).thenReturn(
                new MemberRoleImpactApi.Dependencies(1, 0, 0, 0),
                new MemberRoleImpactApi.Dependencies(0, 0, 0, 0));

        var retired = service.changeStatus("r-held", 3L, RoleStatus.INACTIVE, "r-repl");
        assertEquals(RoleStatus.INACTIVE, retired.getStatus());
        verify(workingWriter).replaceRetiredRoles(List.of("w1"), "r-held", "r-repl");
    }

    // ---- transferMerchantRolesToGroup khi Merchant vào Group ----

    @Test
    void transferMerchantRolesToGroupMovesPoolAndAudits() {
        merchantActor("m9", "MERCHANT_OWNER");
        BusinessRoles owned = role("r-owned", "MERCHANT", "MERCHANT", "m9", "MERCHANT", "m9",
                "ACTIVE", 1L);
        when(merchants.findGroupId("m9")).thenReturn(Optional.of("g1"));
        when(merchantRoles.findByMerchantIdOrderByRoleId("m9")).thenReturn(List.of(
                MerchantRolesAssignment.builder().merchantId("m9").roleId("r-owned")
                        .status("ACTIVE").build()));
        when(roles.findByOwnerScopeAndOwnerIdOrderByRoleId("MERCHANT", "m9"))
                .thenReturn(List.of(owned));
        when(roles.lockById("r-owned")).thenReturn(Optional.of(owned));

        service.transferMerchantRolesToGroup("m9", "g1");
        assertEquals("GROUP", owned.getOwnerScope());
        assertEquals("g1", owned.getOwnerId());
        verify(audits).save(any());
    }

    @Test
    void transferBlockedForNonOwnerAndUnreconciledLegacyLink() {
        merchantActor("m9", "STAFF");
        BusinessException denied = assertThrows(BusinessException.class,
                () -> service.transferMerchantRolesToGroup("m9", "g1"));
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());

        merchantActor("m9", "MERCHANT_OWNER");
        when(merchants.findGroupId("m9")).thenReturn(Optional.of("g1"));
        // Link legacy ACTIVE trỏ role không thuộc pool Merchant: dừng để
        // đối soát, không âm thầm bỏ role khi vào Group.
        when(merchantRoles.findByMerchantIdOrderByRoleId("m9")).thenReturn(List.of(
                MerchantRolesAssignment.builder().merchantId("m9").roleId("r-foreign")
                        .status("ACTIVE").build()));
        when(roles.findByOwnerScopeAndOwnerIdOrderByRoleId("MERCHANT", "m9"))
                .thenReturn(List.of());
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> service.transferMerchantRolesToGroup("m9", "g1"));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatus());
        assertEquals("ROLE_OWNER_RECONCILIATION_REQUIRED", conflict.getMessage());
    }
}
