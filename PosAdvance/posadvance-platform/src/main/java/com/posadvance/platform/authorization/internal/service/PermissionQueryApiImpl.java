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
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PermissionQueryApiImpl implements PermissionQueryApi {
    private final PermissionRepository permissions;
    private final MemberContextApi memberContext;
    private final CurrentActorContextProvider actors;
    private final OrganizationBranchApi branches;
    private final SystemRoleAssignmentApi systemAssignments;
    private final RbacPolicy policy;
    private final CustomerRoleVisibility visibility;
    // @Lazy phá vòng bean: GroupCapabilityLifecycle -> GroupWriteApiImpl
    // -> AuthorizationApiImpl -> PermissionQueryApiImpl -> GroupCapabilityApi.
    // Capability chỉ đọc lúc xử lý request, không cần khi khởi tạo bean;
    // lombok.config đã khai copyableAnnotations để @Lazy sang tham số
    // constructor do @RequiredArgsConstructor sinh ra.
    @Lazy
    private final GroupCapabilityApi capabilities;

    private List<PermissionScope> allowedScopes(String memberScope) {
        if ("SYSTEM".equals(memberScope)) {
            // Directory hệ thống chỉ thấy permission scope SYSTEM được phép cấp,
            // không đổ toàn bộ permission nghiệp vụ cho System Portal.
            return List.of(PermissionScope.SYSTEM);
        }
        // BUSINESS (họ MEMBER_*/MEMBER_ROLE_*) dùng chung mọi context nghiệp vụ,
        // khớp RbacPolicy.isPermissionScopeAllowed; trần cấp theo classification.
        if ("GROUP".equals(memberScope)) {
            return List.of(PermissionScope.GROUP, PermissionScope.BUSINESS,
                    PermissionScope.MERCHANT, PermissionScope.STORE);
        }
        if ("STORE".equals(memberScope)) {
            return List.of(PermissionScope.BUSINESS, PermissionScope.STORE);
        }
        if ("MERCHANT".equals(memberScope)) {
            return List.of(PermissionScope.BUSINESS, PermissionScope.MERCHANT, PermissionScope.STORE);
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
                .requiredCapability(requiredCapability(permission))
                .action(permission.getAction())
                .permissionScope(permission.getPermissionScope())
                .description(permission.getDescription())
                .status(permission.getStatus().name())
                .grantClassification(permission.getGrantClassification())
                .version(permission.getVersion())
                // Cờ delegable/redelegable chỉ theo grant_classification;
                // chưa phân loại (null) luôn false, không fallback cột delegable.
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

    /**
     * Response cho luồng Customer: grantable xét cả capability đã chọn của
     * tổ chức sở hữu role trong WorkingContext hiện tại, kèm
     * disabledReason ổn định. Luồng System (searchByLevel) không qua đây.
     */
    private PermissionsResponse toCustomerResponse(Permissions permission, boolean verifiedOwner,
            java.util.Set<String> selectedCapabilities) {
        PermissionsResponse response = toResponse(permission);
        String capability = requiredCapability(permission);
        String reason = policy.grantDisabledReason(permission.getGrantClassification(),
                permission.getPermissionScope(), permission.getStatus() == RoleStatus.ACTIVE,
                verifiedOwner, capability,
                capability == null || selectedCapabilities.contains(capability));
        response.setGrantable(reason == null);
        response.setDisabledReason(reason);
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
        // Khôi phục baseline nhân viên cửa hàng (StoreStaffBaseline): nhân viên STORE
        // đủ điều kiện nhận bổ sung tập action tối thiểu theo quyết định IAM hiện hành.
        if (roleId.isEmpty() || actor.storeId() == null || !"STORE".equals(actor.membershipScope())
                || memberContext.findCurrentWorking(actor)
                        .filter(work -> StoreStaffBaseline.eligible(actor, work, actor.storeId())).isEmpty())
            return active;
        var effective = new java.util.LinkedHashMap<String, PermissionsResponse>();
        active.forEach(permission -> effective.put(permission.getCode(), permission));
        StoreStaffBaseline.ACTIONS.stream().sorted()
                .forEach(action -> permissions.findByCode(action).filter(StoreStaffBaseline::configured)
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
                // V5_148: SYSTEM_ADMIN giữ full machine.* kể cả mã scope
                // MERCHANT/SERVICE_ONLY; permission nghiệp vụ khác vẫn chỉ
                // scope SYSTEM mới có hiệu lực cho actor hệ thống.
                .filter(permission -> permission.getPermissionScope() == PermissionScope.SYSTEM
                        || (permission.getCode() != null
                                && permission.getCode().startsWith("machine.")))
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
        // System Portal dùng cùng endpoint làm directory hệ thống: actor SYSTEM giữ
        // contract cũ (chỉ scope SYSTEM), không áp bộ lọc delegable/capability
        // của nghiệp vụ và không phân giải WorkingContext Customer.
        boolean systemDirectory = "SYSTEM".equals(actor.membershipScope());
        CustomerRoleVisibility.Context context = systemDirectory ? null : visibility.resolve(actor);
        // Scope eligible của actor; tính redelegable lọc ở query bằng
        // grant_classification (xem redelegableOnly bên dưới).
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
            if (!systemDirectory && !context.visibleRoleScopes().contains(target.name())) {
                // Role đích ngoài WorkingContext: thấy nhưng bị cấm, không trả
                // danh sách permission của scope cấp trên cho cấp dưới.
                throw new BusinessException("ROLE_SCOPE_NOT_ALLOWED_IN_CONTEXT", HttpStatus.FORBIDDEN);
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

        // Catalog theo actor (REVIEW-03/05): Owner thấy cả protected đã
        // phân loại kèm cờ grantable/redelegable; non-owner chỉ thấy
        // REDELEGABLE. Chưa phân loại grantable=false với mọi actor.
        // SYSTEM giữ directory cũ (không lọc classification).
        // Owner của đúng tổ chức trong WorkingContext, không chỉ theo
        // membershipType; luồng System không dùng tín hiệu này.
        boolean verifiedOwner = !systemDirectory && visibility.isVerifiedOwner(actor, context);
        var found = permissions.searchActiveByScopes(pattern, scopes, RoleStatus.ACTIVE,
                !systemDirectory && !verifiedOwner, pageable);
        if (systemDirectory) {
            return found.map(permission -> toResponse(permission, verifiedOwner));
        }
        // Capability đối chiếu theo không gian sở hữu role trong context
        // (Group của nhánh; Merchant độc lập không có Group nên capability
        // chưa chọn, fail-closed khớp cổng sao chép hiện hành).
        java.util.Set<String> selectedCapabilities = capabilities
                .selectedCapabilities(context.groupId()).stream()
                .map(GroupCapabilityApi.Capability::name)
                .collect(java.util.stream.Collectors.toSet());
        return found.map(permission -> toCustomerResponse(permission, verifiedOwner, selectedCapabilities));
    }

    @Override
    public Page<PermissionsResponse> searchByLevel(String keyword, String level, Pageable pageable) {
        CurrentActorContext actor = actors.current();
        if (!"SYSTEM".equals(actor.membershipScope())) {
            throw new BusinessException("SYSTEM_PERMISSION_DENIED", HttpStatus.FORBIDDEN);
        }
        String normalizedLevel = level == null ? "" : level.trim().toUpperCase(Locale.ROOT);
        String pattern = null;
        if (keyword != null && !keyword.isBlank()) {
            pattern = keyword.trim().toLowerCase(Locale.ROOT);
        }
        if ("ADMIN".equals(normalizedLevel)) {
            // Picker role hệ thống thấy scope SYSTEM + toàn bộ machine.*
            // (full AI của SYSTEM_ADMIN), không thấy nghiệp vụ ngoài AI.
            return permissions.searchAdminCatalogue(pattern, PermissionScope.SYSTEM, pageable)
                    .map(permission -> toResponse(permission, false));
        }
        if (!"CUSTOMER".equals(normalizedLevel)) {
            throw new BusinessException("PERMISSION_LEVEL_INVALID", HttpStatus.BAD_REQUEST);
        }
        List<PermissionScope> scopes = List.of(PermissionScope.GROUP, PermissionScope.MERCHANT,
                PermissionScope.STORE, PermissionScope.BUSINESS);
        return permissions.searchCatalogueByScopes(pattern, scopes, pageable)
                .map(permission -> toResponse(permission, false));
    }

    // Ánh xạ xác định resource/code -> capability đã duyệt (FINANCE/SALES/
    // INVENTORY/ACCOUNTING). Không suy diễn capability mới; không khớp = null.
    static String requiredCapability(Permissions permission) {
        String code = permission.getCode() == null ? ""
                : permission.getCode().trim().toUpperCase(Locale.ROOT);
        String resource = permission.getResource() == null ? ""
                : permission.getResource().trim().toUpperCase(Locale.ROOT);
        // Ưu tiên tiền tố mã quyền (chủ thể nghiệp vụ) trước từ khóa phụ:
        // ORDER_PAYMENT_CONFIRM* là bán hàng, không phải FINANCE chỉ vì
        // chứa PAYMENT; preset thu ngân không được đòi capability FINANCE.
        if (code.startsWith("ACCOUNTING_") || code.startsWith("JOURNAL_")
                || code.startsWith("TAX_"))
            return "ACCOUNTING";
        if (code.startsWith("INVENTORY_") || code.startsWith("STOCK")
                || code.startsWith("WAREHOUSE_"))
            return "INVENTORY";
        if (code.startsWith("ORDER_") || code.startsWith("POS_")
                || code.startsWith("SALES_") || code.startsWith("RETURN_")
                || code.startsWith("REFUND_"))
            return "SALES";
        if (code.startsWith("FINANCE_") || code.startsWith("PAYMENT_")
                || code.startsWith("CASH") || code.startsWith("MONEY_")
                || code.startsWith("DEBT_"))
            return "FINANCE";
        // Mã không có tiền tố rõ ràng mới xét resource, vẫn theo thứ tự
        // chủ thể trước từ khóa phụ để tránh khớp nhầm substring.
        if (resource.contains("ACCOUNTING") || resource.contains("JOURNAL"))
            return "ACCOUNTING";
        if (resource.contains("INVENTORY") || resource.contains("STOCK"))
            return "INVENTORY";
        if (resource.contains("ORDER") || resource.contains("POS"))
            return "SALES";
        if (resource.contains("FINANCE") || resource.contains("PAYMENT"))
            return "FINANCE";
        return null;
    }
}
