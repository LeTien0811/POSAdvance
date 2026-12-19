package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.dto.authorization.LocalAuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.EffectivePermissions;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.enums.MembershipScope;
import com.posadvance.platform.common.enums.RoleScope;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthorizationApiImpl implements AuthorizationApi {

    /**
     * Loại tài nguyên ngoài tổ chức đã biết từ contract {@code RequirePermission}
     * và các caller hiện hữu. Module sở hữu vẫn phải kiểm tra lại tài nguyên cụ
     * thể trong transaction của mình; danh sách này chỉ xác định type hợp lệ.
     * Type ngoài danh sách bị từ chối fail-closed thay vì mặc định cho qua.
     */
    private static final Set<String> KNOWN_NON_ORGANIZATION_RESOURCE_TYPES = Set.of(
            "CATEGORY", "PRODUCT", "STORE_PRODUCT", "PRICE", "PROMOTION", "INVENTORY", "UOM",
            // Dot 3B Commit 2b: SystemProductController + Media SYSTEM
            // dung resourceType SYSTEM_PRODUCT; thieu dang ky thi actor
            // ngoai mien SYSTEM bi RESOURCE_SCOPE_DENIED truoc ca kiem
            // tra quyen (bai hoc UOM Dot 3A). Quyen SYSTEM_PRODUCT_*
            // SYSTEM_ONLY nen actor Merchant van PERMISSION_DENIED.
            "SYSTEM_PRODUCT",
            "LOT", "ORDER", "SALES_RETURN", "SALES_REFUND", "FINANCE", "POLICY",
            "ROLE", "PERMISSION", "MEMBERSHIP", "CUSTOMER", "SUPPLIER",
            "MAIL_TEMPLATE", "MAIL_DELIVERY", "SYSTEM", "MACHINE");

    private final CurrentActorContextProvider actors;
    private final MemberContextApi memberContext;
    private final PermissionQueryApi permissions;
    private final BusinessRoleRepository roles;
    private final PermissionRepository permissionRepository;
    private final RbacPolicy policy;
    private final EntityManager entityManager;
    private final OrganizationBranchApi branches;
    private final GroupQueryApi groups;
    private final MerchantQueryApi merchants;
    private final com.posadvance.platform.admin.api.SystemMembershipQueryApi systemMemberships;

    private com.posadvance.platform.finance.api.shift.OperationalShiftGate shiftGate;

    @org.springframework.beans.factory.annotation.Autowired
    void operationalShiftGate(@org.springframework.context.annotation.Lazy
            com.posadvance.platform.finance.api.shift.OperationalShiftGate gate) {
        this.shiftGate = gate;
    }

    private boolean shiftAllows(CurrentActorContext actor, String action, String store,
            List<PermissionsResponse> activePermissions) {
        if (shiftGate == null || "CASH_SHIFT_MANAGEMENT".equals(action)
                || "CASH_SHIFT_RECONCILIATION".equals(action)) return true;
        return shiftGate.allows(actor, store, activePermissions.stream().anyMatch(p ->
                com.posadvance.platform.finance.api.shift.OperationalShiftGate.EXEMPT.equals(p.getCode())));
    }

    private List<String> roleScopes(CurrentActorContext actor) {
        if ("GROUP".equals(actor.membershipScope())) return List.of("GROUP", "MERCHANT", "STORE");
        if ("BUSINESS".equals(actor.membershipScope())) {
            return List.of("BUSINESS", "MERCHANT", "STORE");
        }
        if ("MERCHANT".equals(actor.membershipScope())) {
            return List.of("MERCHANT", "STORE");
        }
        if ("STORE".equals(actor.membershipScope())) {
            return List.of("STORE");
        }
        return List.of();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private boolean roleOwnershipMatches(CurrentActorContext actor, BusinessRoles role) {
        if (role == null || !"ACTIVE".equals(role.getStatus())) return false;
        if ("GROUP".equals(actor.membershipScope())) {
            if (actor.groupId() == null || groups.findById(actor.groupId())
                    .filter(group -> "ACTIVE".equals(group.status())).isEmpty()) return false;
            if (actor.merchantId() != null) {
                var branch = branches.findActiveMerchantBranch(actor.merchantId());
                if (branch.isEmpty() || !actor.groupId().equals(branch.get().groupId())) return false;
            }
            return policy.validRoleOwner(role.isInitialRole(), role.getOwnerScope(), role.getOwnerId(),
                    actor.merchantId(), actor.groupId());
        }
        var branch = branches.findActiveMerchantBranch(actor.merchantId());
        if (branch.isEmpty()) return false;
        return policy.validRoleOwner(role.isInitialRole(), role.getOwnerScope(), role.getOwnerId(),
                actor.merchantId(), branch.get().groupId());
    }


    /**
     * Actor đã xác minh của request hiện tại, hoặc null khi context thiếu
     * định danh tối thiểu. Mọi method kiểm tra đều fail-closed trên null.
     */
    private CurrentActorContext verifiedActor() {
        CurrentActorContext actor = actors.current();
        if (actor == null || !hasText(actor.membershipId()) || !hasText(actor.subject())
                || (!hasText(actor.merchantId())
                        && !("GROUP".equals(actor.membershipScope()) && hasText(actor.groupId())))
                || roleScopes(actor).isEmpty()) {
            return null;
        }
        return actor;
    }

    /**
     * Merchant tham số có thuộc nhánh đã xác minh của actor hay không:
     * Merchant của chính actor, hoặc Merchant ACTIVE trong Group của actor
     * scope GROUP. Chỉ sở hữu permission không đủ để chạm Merchant khác.
     */
    private boolean merchantInsideBranch(CurrentActorContext actor, String merchantId) {
        if (!hasText(merchantId)) {
            return false;
        }
        if (merchantId.equals(actor.merchantId())) {
            return branches.findActiveMerchantBranch(merchantId).isPresent();
        }
        return "GROUP".equals(actor.membershipScope()) && hasText(actor.groupId())
                && branches.findActiveMerchantBranch(merchantId)
                        .filter(branch -> actor.groupId().equals(branch.groupId()))
                        .isPresent();
    }

    /** WorkingContext và Role liên kết của actor còn hiệu lực tại thời điểm kiểm tra. */
    private boolean workingContextValid(CurrentActorContext actor) {
        var working = memberContext.findCurrentWorking(actor);
        var linkedRole = memberContext.findOwnActiveRoleId(actor);
        if (working.isEmpty() || linkedRole.isEmpty() || !linkedRole.get().equals(working.get().roleId())) {
            return false;
        }
        BusinessRoles currentRole = roles.findById(linkedRole.get()).orElse(null);
        return roleOwnershipMatches(actor, currentRole);
    }

    /**
     * Chuẩn hóa quyết định cho phép về Merchant đã đối chiếu nhánh, để actor
     * scope GROUP hành động tại Merchant trong Group nhận đúng merchantId
     * caller kỳ vọng. Quyết định từ chối giữ nguyên, không mang phạm vi.
     */
    private AuthorizationDecisionDto scopedPermit(
            AuthorizationDecisionDto decision, CurrentActorContext actor, String merchantId) {
        if (decision == null || !decision.isAllowed()) {
            return decision == null ? AuthorizationDecisionDto.deny("PERMISSION_DENIED") : decision;
        }
        return AuthorizationDecisionDto.permit(merchantId, actor.membershipId(), actor.membershipType());
    }

    @Override
    public AuthorizationDecisionDto author(
            String action,
            String resourceType,
            String resourceId,
            String storeId,
            String subjectId) {
        CurrentActorContext actor = actors.current();
        if (actor != null && "SYSTEM".equals(actor.membershipScope())) {
            return authorSystem(actor, action, resourceType, subjectId);
        }
        if (actor == null || !hasText(actor.membershipId())
                || (!hasText(actor.merchantId()) && !("GROUP".equals(actor.membershipScope()) && hasText(actor.groupId())))
                || !hasText(actor.subject()) || !actor.subject().equals(subjectId)
                || !hasText(action) || roleScopes(actor).isEmpty()) {
            return AuthorizationDecisionDto.deny("INVALID_ACTOR_OR_PERMISSION");
        }

        String selectedStore = hasText(storeId) ? storeId : actor.storeId();

        if ("STORE".equals(actor.membershipScope()) && hasText(selectedStore)
                && !Objects.equals(selectedStore, actor.storeId())) {
            return AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED");
        }
        if (hasText(selectedStore)) {
            var target = branches.findActiveStoreBranch(selectedStore);
            if (target.isEmpty()) return AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED");
            boolean insideBranch = "GROUP".equals(actor.membershipScope())
                    ? Objects.equals(actor.groupId(), target.get().groupId())
                    : Objects.equals(actor.merchantId(), target.get().merchantId());
            if (!insideBranch) return AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED");
        }
        if (!resourceInsideBranch(actor, resourceType, resourceId, selectedStore)) {
            return AuthorizationDecisionDto.deny("RESOURCE_SCOPE_DENIED");
        }
        var working = memberContext.findCurrentWorking(actor);
        var linkedRole = memberContext.findOwnActiveRoleId(actor);
        if (working.isEmpty() || linkedRole.isEmpty() || !linkedRole.get().equals(working.get().roleId())) {
            return AuthorizationDecisionDto.deny("WORKING_CONTEXT_INVALID");
        }
        BusinessRoles currentRole = roles.findById(linkedRole.get()).orElse(null);
        if (!roleOwnershipMatches(actor, currentRole)) return AuthorizationDecisionDto.deny("ROLE_OWNER_INVALID");
        // ORDER_READ is a legacy STORE-classified code also used by Merchant/Group
        // management roles. A Store role or Store WorkingContext must never turn
        // that grant into authority to query every order in a Merchant.
        if ("ORDER_READ".equals(action) && "MERCHANT".equals(resourceType) && !hasText(storeId)
                && !merchantWideOrderReadScope(actor, working.get(), currentRole)) {
            return AuthorizationDecisionDto.deny("MERCHANT_SCOPE_DENIED");
        }
        // A narrower effective role must not use the parent membership to select
        // a different Store, even when the Store belongs to that same Merchant.
        if ("STORE".equals(currentRole.getRoleScope())
                && (!hasText(selectedStore) || !Objects.equals(actor.storeId(), selectedStore))) {
            return AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED");
        }
        var activePermissions = permissions.findOwnActivePermissions(actor);
        boolean baseline = StoreStaffBaseline.ACTIONS.contains(action)
                && StoreStaffBaseline.eligible(actor, working.get(), selectedStore)
                && permissionRepository.findByCode(action).filter(StoreStaffBaseline::configured).isPresent();
        // WC-03: MANAGE chuẩn bao gồm READ ở chính lớp enforce, dùng chung
        // EffectivePermissions với DTO WorkingContext để UI và API không lệch.
        if (!baseline && !EffectivePermissions.satisfies(
                activePermissions.stream().map(PermissionsResponse::getCode).toList(), action)) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        if (!shiftAllows(actor, action, selectedStore, activePermissions)) {
            return AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED");
        }
        return AuthorizationDecisionDto.permit(actor.merchantId(), actor.membershipId(), actor.membershipType());
    }


    private boolean merchantWideOrderReadScope(CurrentActorContext actor,
            com.posadvance.platform.membership.api.working.WorkingContextView working, BusinessRoles role) {
        if (!Objects.equals(actor.membershipScope(), working.scope())
                || !Objects.equals(actor.membershipId(), working.memberId())
                || !hasText(actor.workingId()) || !actor.workingId().equals(working.workingId())
                || !"WORKING".equals(working.status())) return false;
        if ("MERCHANT".equals(working.scope())) {
            return actor.membershipDomain() == com.posadvance.platform.common.context.MembershipDomain.MERCHANT
                    && Objects.equals(actor.merchantId(), working.workingSpaceId())
                    && "MERCHANT".equals(role.getRoleScope());
        }
        if ("GROUP".equals(working.scope())) {
            return actor.membershipDomain() == com.posadvance.platform.common.context.MembershipDomain.GROUP
                    && hasText(actor.groupId()) && actor.groupId().equals(working.workingSpaceId())
                    && ("GROUP".equals(role.getRoleScope()) || "MERCHANT".equals(role.getRoleScope()));
        }
        return false;
    }

    @Override
    public AuthorizationDecisionDto authorizeMachineChatContinuation(CurrentActorContext saved) {
        if (saved == null || !Set.of("GROUP", "MERCHANT", "STORE", "BUSINESS").contains(saved.membershipScope())) {
            return AuthorizationDecisionDto.deny("INVALID_ACTOR_OR_PERMISSION");
        }
        // Resolve live working context; never install a service identity as a human actor.
        var actor = memberContext.resolveWorkflowMember(saved);
        if (!saved.equals(actor) || memberContext.findWorkflowWorking(actor).isEmpty()) {
            return AuthorizationDecisionDto.deny("WORKING_CONTEXT_INVALID");
        }
        var linkedRole = memberContext.findWorkflowActiveRoleId(actor);
        if (linkedRole.isEmpty() || !Objects.equals(actor.roleId(), linkedRole.get())
                || !roleOwnershipMatches(actor, roles.findById(linkedRole.get()).orElse(null))) {
            return AuthorizationDecisionDto.deny("ROLE_OWNER_INVALID");
        }
        var activePermissions = permissions.findWorkflowActivePermissions(actor);
        if (activePermissions.stream().noneMatch(p -> "machine.ai.request.create".equals(p.getCode()))) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        if (!shiftAllows(actor, "machine.ai.request.create", actor.storeId(), activePermissions)) {
            return AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED");
        }
        return AuthorizationDecisionDto.permit(actor.merchantId(), actor.membershipId(), actor.membershipType());
    }

    /**
     * Actor hệ thống: revalidate SystemMembership ACTIVE thuộc đúng subject,
     * Keycloak Role "System" chính xác và permission được cấp qua System Role.
     * Token cũ sau thu hồi membership bị từ chối; quyền nghiệp vụ của cùng
     * danh tính không được hợp nhất vào ngữ cảnh hệ thống.
     */
    private AuthorizationDecisionDto authorSystem(CurrentActorContext actor, String action,
            String resourceType, String subjectId) {
        if (!hasText(actor.membershipId()) || !hasText(actor.subject())
                || !actor.subject().equals(subjectId) || !hasText(action)
                || !hasText(resourceType)) {
            return AuthorizationDecisionDto.deny("INVALID_ACTOR_OR_PERMISSION");
        }
        java.util.UUID membershipId;
        try {
            membershipId = java.util.UUID.fromString(actor.membershipId());
        } catch (IllegalArgumentException ex) {
            return AuthorizationDecisionDto.deny("INVALID_ACTOR_OR_PERMISSION");
        }
        var membership = systemMemberships.activeByMembershipId(membershipId);
        if (membership.isEmpty() || !actor.subject().equals(membership.get().keycloakUserId())
                || !"ACTIVE".equals(membership.get().status())
                || !com.posadvance.platform.common.security.SecurityUtils.hasExactKeycloakRole(
                        com.posadvance.platform.common.security.SecurityUtils.requireAuthenticatedJwt(),
                        com.posadvance.platform.common.security.SecurityUtils.SYSTEM_KEYCLOAK_ROLE)) {
            return AuthorizationDecisionDto.deny("SYSTEM_MEMBERSHIP_INVALID");
        }
        // WC-03: SYSTEM_MEMBER_MANAGE bao gồm SYSTEM_MEMBER_READ khi enforce,
        // cùng quy tắc expand với DTO WorkingContext.
        var grantedCodes = permissions.findOwnActivePermissions(actor).stream()
                .map(PermissionsResponse::getCode).toList();
        if (EffectivePermissions.satisfies(grantedCodes, action)) {
            return AuthorizationDecisionDto.permit(null, actor.membershipId(), actor.membershipType());
        }
        return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
    }

    /**
     * AUTH-10 fail-closed: tài nguyên tổ chức được nêu tên phải thuộc nhánh đã
     * xác minh của actor; chỉ sở hữu permission không đủ để chạm Group/Merchant/
     * Store của tenant khác. Type rỗng/null hoặc ngoài whitelist bị từ chối.
     * Type đã biết nhưng không kèm resourceId giữ hành vi kiểm tra permission
     * thuần túy hiện hữu; module sở hữu kiểm tra lại tài nguyên cụ thể trong
     * transaction của mình.
     */
    private boolean resourceInsideBranch(CurrentActorContext actor, String resourceType,
            String resourceId, String selectedStore) {
        if (!hasText(resourceType)) return false;
        if (KNOWN_NON_ORGANIZATION_RESOURCE_TYPES.contains(resourceType)) return true;
        if (!hasText(resourceId)) {
            return "GROUP".equals(resourceType) || "MERCHANT".equals(resourceType)
                    || "STORE".equals(resourceType);
        }
        return switch (resourceType) {
            case "GROUP" -> resourceId.equals(actor.groupId())
                    || (hasText(actor.merchantId()) && branches.findActiveMerchantBranch(actor.merchantId())
                            .filter(branch -> resourceId.equals(branch.groupId())).isPresent());
            case "MERCHANT" -> resourceId.equals(actor.merchantId())
                    || ("GROUP".equals(actor.membershipScope()) && hasText(actor.groupId())
                            && branches.findActiveMerchantBranch(resourceId)
                                    .filter(branch -> actor.groupId().equals(branch.groupId())).isPresent());
            case "STORE" -> resourceId.equals(selectedStore)
                    && branches.findActiveStoreBranch(resourceId)
                            .filter(branch -> "GROUP".equals(actor.membershipScope())
                                    ? Objects.equals(actor.groupId(), branch.groupId())
                                    : Objects.equals(actor.merchantId(), branch.merchantId()))
                            .isPresent();
            default -> false;
        };
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public AuthorizationDecisionDto lockAndAuthorize(String action, String storeId, String subjectId) {
        CurrentActorContext actor = actors.current();

        if (actor == null || !hasText(actor.membershipId())
                || (!hasText(actor.merchantId()) && !("GROUP".equals(actor.membershipScope()) && hasText(actor.groupId())))
                || !hasText(actor.subject()) || !actor.subject().equals(subjectId) || !hasText(action)
                || roleScopes(actor).isEmpty() || (hasText(storeId) && !Objects.equals(storeId, actor.storeId()))) {
            return AuthorizationDecisionDto.deny("INVALID_ACTOR_OR_SCOPE");
        }
        String groupId = actor.groupId();
        if (actor.merchantId() != null) {
            merchants.lockActiveMerchant(actor.merchantId());
            var branch = branches.findActiveMerchantBranch(actor.merchantId());
            if (branch.isEmpty()) return AuthorizationDecisionDto.deny("BRANCH_INVALID");
            if (groupId != null && !groupId.equals(branch.get().groupId())) return AuthorizationDecisionDto.deny("BRANCH_INVALID");
            groupId = branch.get().groupId();
        }
        if (groupId != null && !"ACTIVE".equals(groups.lockById(groupId).status())) {
            return AuthorizationDecisionDto.deny("BRANCH_INVALID");
        }
        var roleId = memberContext.lockOwnActiveRoleId(actor);
        if (roleId.isEmpty()) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        var working = memberContext.lockCurrentWorking(actor);
        if (working.isEmpty() || !roleId.get().equals(working.get().roleId())) {
            return AuthorizationDecisionDto.deny("WORKING_CONTEXT_INVALID");
        }

        BusinessRoles role = roles.lockById(roleId.get()).orElse(null);
        if (role == null) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
        if (!roleOwnershipMatches(actor, role)) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        String effectiveStore = storeId == null ? actor.storeId() : storeId;
        if (StoreStaffBaseline.ACTIONS.contains(action)
                && StoreStaffBaseline.eligible(actor, working.get(), effectiveStore)) {
            var baselinePermission = permissionRepository.lockByCode(action);
            if (baselinePermission.filter(StoreStaffBaseline::configured).isPresent()) {
                if (shiftGate != null && !shiftAllows(actor, action, effectiveStore,
                        permissions.findOwnActivePermissions(actor))) {
                    return AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED");
                }
                return AuthorizationDecisionDto.permit(actor.merchantId(), actor.membershipId(), actor.membershipType());
            }
        }
        Permissions permission = permissionRepository.findByCode(action).orElse(null);
        if (permission == null) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        var link = permissionRepository.lockRolePermission(roleId.get(), permission.getPermissionId()).orElse(null);
        if (link == null) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
        permission = permissionRepository.lockByCode(action).orElse(null);
        if (permission == null) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
        MembershipScope memberScope;
        RoleScope roleScope;
        try {
            memberScope = MembershipScope.valueOf(actor.membershipScope());
            roleScope = RoleScope.valueOf(role.getRoleScope());
        } catch (IllegalArgumentException | NullPointerException ex) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        if (!link.isActive() || !link.getPermissionId().equals(permission.getPermissionId())
                || !action.equals(permission.getCode()) || permission.getStatus() != RoleStatus.ACTIVE
                || !policy.isPermissionScopeAllowed(memberScope, roleScope, permission.getPermissionScope())) {
            return AuthorizationDecisionDto.deny("PERMISSION_DENIED");
        }
        if (shiftGate != null && !shiftAllows(actor, action, effectiveStore,
                permissions.findOwnActivePermissions(actor))) {
            return AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED");
        }
        return AuthorizationDecisionDto.permit(actor.merchantId(), actor.membershipId(), actor.membershipType());
    }

    @Override
    public AuthorizationDecisionDto checkStoreAccess(String keycloakUserId, String storeId) {
        CurrentActorContext actor = verifiedActor();
        if (actor == null || !actor.subject().equals(keycloakUserId) || !hasText(storeId)) {
            return AuthorizationDecisionDto.deny("INVALID_ACTOR_OR_STORE");
        }
        if ("STORE".equals(actor.membershipScope()) && !storeId.equals(actor.storeId())) {
            return AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED");
        }
        var branch = branches.findActiveStoreBranch(storeId);
        if (branch.isEmpty()) {
            return AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED");
        }
        boolean insideBranch = "GROUP".equals(actor.membershipScope())
                ? Objects.equals(actor.groupId(), branch.get().groupId())
                : Objects.equals(actor.merchantId(), branch.get().merchantId());
        if (!insideBranch || !workingContextValid(actor)) {
            return AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED");
        }
        return AuthorizationDecisionDto.permit(
                branch.get().merchantId(), actor.membershipId(), actor.membershipType());
    }

    @Override
    public AuthorizationDecisionDto checkPermission(
            String merchantId, String keycloakUserId, String permission) {
        CurrentActorContext actor = verifiedActor();
        if (actor == null || !actor.subject().equals(keycloakUserId) || !hasText(permission)) {
            return AuthorizationDecisionDto.deny("INVALID_ACTOR_OR_PERMISSION");
        }
        if (!merchantInsideBranch(actor, merchantId)) {
            return AuthorizationDecisionDto.deny("MERCHANT_SCOPE_DENIED");
        }
        // Store của actor chỉ dùng khi thuộc đúng Merchant đang kiểm tra;
        // actor GROUP/Merchant không gắn Store thì kiểm tra ở cấp Merchant.
        String selectedStore = hasText(actor.storeId())
                && branches.findActiveStoreBranch(actor.storeId())
                        .filter(branch -> merchantId.equals(branch.merchantId()))
                        .isPresent()
                ? actor.storeId() : null;
        if ("STORE".equals(actor.membershipScope()) && selectedStore == null) {
            return AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED");
        }
        return scopedPermit(
                author(permission, "MERCHANT", merchantId, selectedStore, actor.subject()),
                actor, merchantId);
    }

    @Override
    public AuthorizationDecisionDto authorize(String action, String resourceType, String resourceId,
            String merchantId, String storeId) {
        CurrentActorContext actor = verifiedActor();
        if (actor == null || !hasText(action)) {
            return AuthorizationDecisionDto.deny("INVALID_ACTOR_OR_PERMISSION");
        }
        if (!merchantInsideBranch(actor, merchantId)) {
            return AuthorizationDecisionDto.deny("MERCHANT_SCOPE_DENIED");
        }
        if ("ORDER_READ".equals(action) && "MERCHANT".equals(resourceType) && !hasText(storeId)
                && !merchantId.equals(resourceId)) {
            return AuthorizationDecisionDto.deny("RESOURCE_SCOPE_DENIED");
        }
        if (hasText(storeId)) {
            boolean storeInMerchant = branches.findActiveStoreBranch(storeId)
                    .filter(branch -> merchantId.equals(branch.merchantId()))
                    .isPresent();
            if (!storeInMerchant) {
                return AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED");
            }
        }
        return scopedPermit(
                author(action, resourceType, resourceId, storeId, actor.subject()),
                actor, merchantId);
    }

    @Override
    public LocalAuthorizationDecisionDto checkPermissionForLocalTransaction(
            CurrentActorContext actor, String permission) {
        String decisionId = UUID.randomUUID().toString();
        CurrentActorContext current = verifiedActor();
        boolean sameActor = actor != null && current != null
                && Objects.equals(actor.subject(), current.subject())
                && Objects.equals(actor.membershipId(), current.membershipId())
                && Objects.equals(actor.merchantId(), current.merchantId())
                && (!hasText(actor.storeId()) || actor.storeId().equals(current.storeId()));
        if (!sameActor || !hasText(permission) || !hasText(current.merchantId())) {
            return new LocalAuthorizationDecisionDto(
                    false, decisionId, "INVALID_ACTOR_OR_PERMISSION", null, null, null);
        }
        AuthorizationDecisionDto decision = author(
                permission, "MERCHANT", current.merchantId(), current.storeId(), current.subject());
        if (decision == null || !decision.isAllowed()) {
            return new LocalAuthorizationDecisionDto(
                    false, decisionId,
                    decision == null ? "PERMISSION_DENIED" : decision.reason(),
                    null, null, null);
        }
        return new LocalAuthorizationDecisionDto(
                true, decisionId, "AUTHORIZED",
                current.merchantId(), current.membershipId(), current.membershipType());
    }
}
