package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.posadvance.platform.authorization.internal.service.StoreStaffBaseline;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PermissionQueryApiImpl implements PermissionQueryApi {
    private final PermissionRepository permissions;
    private final MemberContextApi memberContext;
    private final CurrentActorContextProvider actors;
    private final OrganizationBranchApi branches;
    private final com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi systemAssignments;
    private final RbacPolicy policy;

    private List<PermissionScope> allowedScopes(String memberScope) {
        if ("SYSTEM".equals(memberScope)) {
            // Directory hệ thống chỉ thấy permission scope SYSTEM được phép cấp,
            // không đổ toàn bộ permission nghiệp vụ cho System Portal.
            return List.of(PermissionScope.SYSTEM);
        }
        if ("GROUP".equals(memberScope)) {
            return List.of(PermissionScope.GROUP, PermissionScope.MERCHANT, PermissionScope.STORE);
        }
        if ("STORE".equals(memberScope)) {
            return List.of(PermissionScope.STORE);
        }
        if ("MERCHANT".equals(memberScope)) {
            return List.of(PermissionScope.MERCHANT, PermissionScope.STORE);
        }
        if ("BUSINESS".equals(memberScope)) {
            return List.of(PermissionScope.BUSINESS, PermissionScope.MERCHANT, PermissionScope.STORE);
        }
        throw new BusinessException("USER_CONTEXT_NOT_FOUND", HttpStatus.FORBIDDEN);
    }

    private PermissionsResponse toResponse(Permissions permission) {
        return PermissionsResponse.builder()
                .permissionId(permission.getPermissionId())
                .code(permission.getCode())
                .resource(permission.getResource())
                .action(permission.getAction())
                .permissionScope(permission.getPermissionScope())
                .description(permission.getDescription())
                .status(permission.getStatus().name())
                // Cờ delegable đọc cột tường minh V5_77, fail-closed null/false.
                .delegable(permission.getStatus() == RoleStatus.ACTIVE
                        && policy.isRedelegable(permission.getGrantClassification(),
                                permission.getDelegable(), permission.getPermissionScope()))
                .systemOnly(permission.getPermissionScope() == PermissionScope.SYSTEM)
                .redelegable(permission.getStatus() == RoleStatus.ACTIVE
                        && policy.isRedelegable(permission.getGrantClassification(),
                                permission.getDelegable(), permission.getPermissionScope()))
                .build();
    }

    private PermissionsResponse toResponse(Permissions permission, boolean verifiedOwner) {
        PermissionsResponse response = toResponse(permission);
        response.setGrantable(permission.getStatus() == RoleStatus.ACTIVE
                && policy.isGrantableForActor(permission.getGrantClassification(),
                        permission.getDelegable(), permission.getPermissionScope(), verifiedOwner));
        return response;
    }

    @Override
    public List<PermissionsResponse> findOwnActivePermissions(CurrentActorContext actor) {
        if (actor != null && "SYSTEM".equals(actor.membershipScope())) {
            return activeSystemPermissions(actor);
        }
        if (actor == null || ((actor.merchantId() == null || actor.merchantId().isBlank())
                && (actor.groupId() == null || actor.groupId().isBlank()))) {
            throw new BusinessException("USER_CONTEXT_NOT_FOUND", HttpStatus.FORBIDDEN);
        }
        var roleId = memberContext.findOwnActiveRoleId(actor);
        var active = activePermissions(actor, roleId);
        // Khôi phục baseline nhân viên cửa hàng (StoreStaffBaseline): nhân viên STORE đủ điều kiện nhận bổ sung tập action tối thiểu theo quyết định IAM hiện hành.
        if (roleId.isEmpty() || actor.storeId() == null || !"STORE".equals(actor.membershipScope())
                || memberContext.findCurrentWorking(actor)
                    .filter(work -> StoreStaffBaseline.eligible(actor, work, actor.storeId())).isEmpty()) return active;
        var effective = new java.util.LinkedHashMap<String, PermissionsResponse>();
        active.forEach(permission -> effective.put(permission.getCode(), permission));
        StoreStaffBaseline.ACTIONS.stream().sorted().forEach(action ->
                permissions.findByCode(action).filter(StoreStaffBaseline::configured)
                        .ifPresent(permission -> effective.putIfAbsent(action, toResponse(permission))));
        return List.copyOf(effective.values());
    }

    @Override
    public List<PermissionsResponse> findWorkflowActivePermissions(CurrentActorContext actor) {
        if (actor == null || ((actor.merchantId() == null || actor.merchantId().isBlank())
                && (actor.groupId() == null || actor.groupId().isBlank()))) {
            throw new BusinessException("USER_CONTEXT_NOT_FOUND", HttpStatus.FORBIDDEN);
        }
        var roleId = memberContext.findWorkflowActiveRoleId(actor);
        return activePermissions(actor, roleId);
    }

    /** Permission hệ thống của chính actor qua System Role đã liên kết. */
    private List<PermissionsResponse> activeSystemPermissions(CurrentActorContext actor) {
        if (actor.membershipId() == null || actor.membershipId().isBlank()) {
            throw new BusinessException("USER_CONTEXT_NOT_FOUND", HttpStatus.FORBIDDEN);
        }
        return systemAssignments.activeRoleIds(actor.membershipId()).stream()
                .flatMap(roleId -> permissions.findActiveForRole(roleId, RoleStatus.ACTIVE).stream())
                .filter(permission -> permission.getPermissionScope() == PermissionScope.SYSTEM)
                .collect(java.util.stream.Collectors.toMap(
                        Permissions::getCode, this::toResponse, (first, duplicate) -> first,
                        java.util.TreeMap::new))
                .values().stream().toList();
    }

    private List<PermissionsResponse> activePermissions(CurrentActorContext actor, java.util.Optional<String> roleId) {
        if (roleId.isEmpty()) {
            return List.of();
        }
        List<PermissionScope> scopes = allowedScopes(actor.membershipScope());
        List<String> roleScopes = new ArrayList<>();
        for (PermissionScope scope : scopes) {
            roleScopes.add(scope.name());
        }
        List<Permissions> found;
        if ("GROUP".equals(actor.membershipScope())) {
            found = permissions.findOwnGroupRolePermissions(roleId.get(), actor.groupId(), roleScopes, scopes,
                    RoleStatus.ACTIVE, PermissionScope.MERCHANT, PermissionScope.STORE);
        } else {
            var branch = branches.findActiveMerchantBranch(actor.merchantId())
                    .orElseThrow(() -> new BusinessException("USER_CONTEXT_NOT_FOUND", HttpStatus.FORBIDDEN));
            found = permissions.findOwnRolePermissions(roleId.get(), actor.merchantId(), branch.groupId(), roleScopes,
                    scopes, RoleStatus.ACTIVE, PermissionScope.GROUP, PermissionScope.MERCHANT, PermissionScope.STORE);
        }
        List<PermissionsResponse> result = new ArrayList<>();
        for (Permissions permission : found) {
            result.add(toResponse(permission));
        }
        return List.copyOf(result);
    }

    @Override
    public Page<PermissionsResponse> search(String keyword, String roleScope, Pageable pageable) {
        CurrentActorContext actor = actors.current();
        // System Portal dùng cùng endpoint làm directory hệ thống: actor SYSTEM giữ contract cũ
        // (chỉ scope SYSTEM), không áp bộ lọc delegable của nghiệp vụ.
        boolean systemDirectory = "SYSTEM".equals(actor.membershipScope());
        // Scope eligible của actor; tính delegable lọc ở query bằng cột
        // delegable (xem delegableOnly bên dưới), không suy từ scope nữa.
        List<PermissionScope> scopes = new ArrayList<>(allowedScopes(actor.membershipScope()));
        if (roleScope != null && !roleScope.isBlank()) {
            com.posadvance.platform.common.enums.RoleScope target;
            com.posadvance.platform.common.enums.MembershipScope member;
            try {
                target = com.posadvance.platform.common.enums.RoleScope.valueOf(
                        roleScope.trim().toUpperCase(Locale.ROOT));
                member = com.posadvance.platform.common.enums.MembershipScope.valueOf(
                        actor.membershipScope());
            } catch (IllegalArgumentException | NullPointerException ex) {
                throw new BusinessException("ROLE_SCOPE_INVALID", HttpStatus.BAD_REQUEST);
            }
            // Lọc tiếp theo Role đích: quyền không gắn được vào Role đó không hiển thị.
            scopes.retainAll(policy.eligiblePermissionScopes(member, target));
        }
        if (scopes.isEmpty()) {
            return org.springframework.data.domain.Page.empty(pageable);
        }

        String pattern = null;
        if (keyword != null && !keyword.isBlank()) {
            pattern = keyword.trim().toLowerCase(Locale.ROOT);
        }

        // Catalog nghiệp vụ chỉ hiện permission delegable=true; directory hệ
        // thống giữ contract cũ (không lọc delegable).
        // Catalog theo actor (REVIEW-03): Owner thấy cả protected
        // (delegable=false đã phân loại) kèm cờ grantable/redelegable;
        // non-owner chỉ thấy delegable=true. SYSTEM giữ directory cũ.
        boolean verifiedOwner = "MERCHANT_OWNER".equals(actor.membershipType())
                || "GROUP_OWNER".equals(actor.membershipType())
                || "BUSINESS_OWNER".equals(actor.membershipType());
        return permissions.searchActiveByScopes(pattern, scopes, RoleStatus.ACTIVE,
                !systemDirectory && !verifiedOwner, pageable)
                .map(permission -> toResponse(permission, verifiedOwner));
    }

}
