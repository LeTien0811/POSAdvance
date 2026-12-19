package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.CreatePermissionRequest;
import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.CreateRoleRequest;
import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.UpdatePermissionRequest;
import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.UpdateRoleRequest;
import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.entity.RoleChangeAudit;
import com.posadvance.platform.authorization.internal.entity.RolePermissionsAssignment;
import com.posadvance.platform.authorization.internal.repository.audit.RoleAuditRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi;
import com.posadvance.platform.admin.api.SystemMembershipQueryApi;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ghi catalogue Role/Permission cấp hệ thống cho System Portal.
 * Hàm mới riêng, không dùng lại BusinessRoleManagementService vì luồng
 * nghiệp vụ cấm sửa role mẫu hệ thống (initialRole). Phân quyền theo
 * permission SYSTEM_ROLE_MANAGEMENT ở controller, service chỉ chốt actor
 * miền SYSTEM. Mọi sửa/xóa khóa dòng pessimistic trong transaction và
 * kiểm tra expectedVersion (cả role và permission) để hai admin không ghi đè nhau.
 * Xóa = chuyển INACTIVE; còn phụ thuộc thì chặn 409, thay thế đồng bộ
 * để giai đoạn sau.
 *
 * <p>Chống leo thang đặc quyền: actor không giữ role SYSTEM_ADMIN bị áp
 * trần quyền khi tạo/sửa role scope SYSTEM (chỉ gắn permission hệ thống
 * chính actor đang giữ hiệu lực), không được mới gắn
 * SYSTEM_ROLE_MANAGEMENT, và không sửa/ngừng dùng permission đang gắn
 * cho SYSTEM_ADMIN. Role scope khách hàng không áp trần này vì đó là
 * catalogue mẫu nghiệp vụ, không cấp quyền miền SYSTEM cho actor; việc
 * gán các role đó cho member vẫn qua luồng nghiệp vụ có trần riêng.
 */
@Service
@RequiredArgsConstructor
public class SystemCatalogueWriteService {
    private static final Set<String> ROLE_SCOPES = Set.of("SYSTEM", "GROUP", "MERCHANT", "STORE", "BUSINESS");
    private static final Set<PermissionScope> CUSTOMER_SCOPES = Set.of(PermissionScope.GROUP,
            PermissionScope.MERCHANT, PermissionScope.STORE, PermissionScope.BUSINESS);

    @org.springframework.beans.factory.annotation.Value("${app.authorization.group-owner-role-code:GROUP_OWNER}")
    private String groupOwnerRoleCode;

    private final BusinessRoleRepository roles;
    private final PermissionRepository permissions;
    private final CurrentActorContextProvider actors;
    private final MemberRoleImpactApi roleImpact;
    private final SystemRoleAssignmentApi systemAssignments;
    private final EntityManager entityManager;
    private final RoleAuditRepository audits;
    private final NativeIdentityFenceApi identityFence;
    private final SystemMembershipQueryApi systemMemberships;
    private final ObjectMapper mapper;

    /** Tạo role mẫu owner SYSTEM kèm tập permission đã kiểm tra cấp. */
    @Transactional
    public BusinessRolesResponse createRole(CreateRoleRequest request) {
        requireSystemActor();
        String code = requireCode(request == null ? null : request.code());
        String scope = requireRoleScope(request.roleScope());
        if (roles.findByCodeAndRoleScope(code, scope).isPresent()) {
            throw conflict("ROLE_CODE_EXISTS");
        }
        List<Permissions> granted = validatePermissions(scope, request.permissionCodes());
        requireGrantCeiling(scope, granted, Set.of());
        BusinessRoles role = new BusinessRoles();
        role.setRoleId(UUID.randomUUID().toString());
        role.setCode(code);
        role.setName(requireText(request.name(), "ROLE_NAME_REQUIRED"));
        role.setDescription(request.description() == null ? "" : request.description().trim());
        role.setRoleScope(scope);
        role.setOwnerScope("SYSTEM");
        role.setOwnerId(null);
        role.setCreatedScope("SYSTEM");
        role.setInitialRole(true);
        role.setStatus("ACTIVE");
        role.setVersion(0L);
        roles.saveAndFlush(role);
        granted.forEach(permission -> link(role.getRoleId(), permission.getPermissionId()));
        audit("SYSTEM_CATALOGUE_ROLE_CREATED", role.getRoleId(), null, Map.of(),
                roleState(role, granted));
        return roleResponse(role, granted);
    }

    /** Sửa tên/mô tả và diff tập permission của role trong một transaction đã khóa. */
    @Transactional
    public BusinessRolesResponse updateRole(String roleId, UpdateRoleRequest request) {
        requireSystemActor();
        BusinessRoles role = lockCatalogueRole(roleId);
        requireVersion(role, request == null ? null : request.expectedVersion());
        List<Permissions> granted = validatePermissions(role.getRoleScope(),
                request.permissionCodes());
        requireGrantCeiling(role.getRoleScope(), granted, activePermissionCodes(role.getRoleId()));
        Map<String, Object> before = roleState(role, linkedPermissions(role.getRoleId()));
        role.setName(requireText(request.name(), "ROLE_NAME_REQUIRED"));
        role.setDescription(request.description() == null ? "" : request.description().trim());
        Set<String> wanted = granted.stream().map(Permissions::getPermissionId).collect(Collectors.toSet());
        for (RolePermissionsAssignment existing : permissions.findLinksForRole(role.getRoleId())) {
            // Liên kết active tới permission đã INACTIVE được giữ nguyên:
            // form chỉ gửi permission ACTIVE nên vắng mặt không phải ý gỡ.
            Permissions linked = permissions.findById(existing.getPermissionId()).orElse(null);
            boolean preservedInactive = existing.isActive() && linked != null
                    && linked.getStatus() != RoleStatus.ACTIVE;
            boolean keep = preservedInactive || wanted.contains(existing.getPermissionId());
            if (existing.isActive() != keep) {
                existing.setActive(keep);
                entityManager.merge(existing);
            }
            wanted.remove(existing.getPermissionId());
        }
        wanted.forEach(permissionId -> link(role.getRoleId(), permissionId));
        entityManager.flush();
        audit("SYSTEM_CATALOGUE_ROLE_UPDATED", role.getRoleId(), null, before,
                roleState(role, linkedPermissions(role.getRoleId())));
        return roleResponse(role, granted);
    }

    /**
     * Chuyển trạng thái role. INACTIVE không kèm role thay thế: còn phụ
     * thuộc thì chặn 409 như cũ. Kèm replacementRoleId: chuyển toàn bộ
     * assignment sang role đích rồi mới INACTIVE, theo thứ tự khóa toàn
     * cục duy nhất khớp luồng nghiệp vụ: identity fence trên tập holder
     * + actor -> khóa hai role theo roleId tăng dần -> kiểm tra lại
     * holder trong lock (holder mới ngoài fence thì 409 thử lại) ->
     * kiểm tra role đích -> chuyển assignment -> đếm lại bằng 0 ->
     * INACTIVE -> audit. Invitation/renewal chưa chuyển được nên chặn
     * kèm breakdown, không im lặng bỏ qua.
     */
    @Transactional
    public BusinessRolesResponse changeRoleStatus(String roleId, String status, Long expectedVersion,
            String replacementRoleId) {
        requireSystemActor();
        String target = requireStatus(status);
        String replacement = replacementRoleId == null || replacementRoleId.isBlank()
                ? null : replacementRoleId.trim();
        if (replacement == null || !"INACTIVE".equals(target)) {
            if (replacement != null) {
                throw invalid("ROLE_REPLACEMENT_INVALID");
            }
            BusinessRoles role = lockCatalogueRole(roleId);
            requireVersion(role, expectedVersion);
            if ("INACTIVE".equals(target)) {
                requireNotOnboardingRole(role);
            }
            String beforeStatus = role.getStatus();
            if ("INACTIVE".equals(target) && !"INACTIVE".equals(role.getStatus())) {
                var dependencies = roleImpact.countRetirementDependencies(role.getRoleId());
                long total = dependencies.working() + dependencies.invitations()
                        + dependencies.renewals() + dependencies.legacyLinks();
                if (total > 0) {
                    throw conflict("ROLE_IN_USE:" + total);
                }
            }
            role.setStatus(target);
            entityManager.flush();
            audit("SYSTEM_CATALOGUE_ROLE_STATUS_CHANGED", role.getRoleId(), null,
                    Map.of("code", role.getCode(), "status", beforeStatus),
                    Map.of("code", role.getCode(), "status", target));
            return roleResponse(role, List.of());
        }
        if (replacement.equals(roleId == null ? "" : roleId.trim())) {
            throw invalid("ROLE_REPLACEMENT_INVALID");
        }
        // Tập holder trước fence: working (customer) + gán miền SYSTEM.
        var workingUses = roleImpact.currentWorkingRoleUses(roleId.trim());
        var systemMemberIds = systemAssignments.listActiveAssignmentMemberIds(roleId.trim());
        java.util.TreeSet<String> subjects = new java.util.TreeSet<>();
        subjects.add(actors.current().subject());
        workingUses.forEach(use -> subjects.add(use.subject()));
        systemMemberIds.forEach(memberId -> subjects.add(systemSubject(memberId)));
        java.util.TreeSet<String> fencedWorking = new java.util.TreeSet<>(
                workingUses.stream().map(MemberRoleImpactApi.WorkingRoleUse::workingId).toList());
        java.util.TreeSet<String> fencedSystem = new java.util.TreeSet<>(systemMemberIds);
        return identityFence.withinUsers(List.copyOf(subjects), () -> {
            // Khóa hai role theo roleId tăng dần, không khóa ngược thứ tự.
            String firstId = roleId.trim().compareTo(replacement) < 0 ? roleId.trim() : replacement;
            String secondId = firstId.equals(roleId.trim()) ? replacement : roleId.trim();
            BusinessRoles first = lockCatalogueRole(firstId);
            BusinessRoles second = lockCatalogueRole(secondId);
            BusinessRoles source = firstId.equals(roleId.trim()) ? first : second;
            requireNotOnboardingRole(source);
            BusinessRoles dest = source == first ? second : first;
            requireVersion(source, expectedVersion);
            if ("INACTIVE".equals(source.getStatus())) {
                throw conflict("ROLE_ALREADY_INACTIVE");
            }
            // Holder phát sinh ngoài fence: rollback, thử lại từ đầu.
            var nowWorking = roleImpact.currentWorkingRoleUses(source.getRoleId());
            var nowSystem = systemAssignments.listActiveAssignmentMemberIds(source.getRoleId());
            boolean holdersChanged = nowWorking.stream()
                    .anyMatch(use -> !fencedWorking.contains(use.workingId()))
                    || nowSystem.stream().anyMatch(id -> !fencedSystem.contains(id));
            if (holdersChanged) {
                throw conflict("ROLE_REPLACEMENT_HOLDERS_CHANGED");
            }
            if (!"ACTIVE".equals(dest.getStatus())
                    || !source.getRoleScope().equals(dest.getRoleScope())) {
                throw invalid("ROLE_REPLACEMENT_INVALID");
            }
            requireGrantCeiling(dest.getRoleScope(),
                    linkedPermissions(dest.getRoleId()).stream()
                            .filter(p -> p.getStatus() == RoleStatus.ACTIVE).toList(),
                    activePermissionCodes(dest.getRoleId()));
            var dependencies = roleImpact.countRetirementDependencies(source.getRoleId());
            if (dependencies.invitations() > 0 || dependencies.renewals() > 0) {
                throw conflict("ROLE_REPLACEMENT_BLOCKED:invitations=" + dependencies.invitations()
                        + ",renewals=" + dependencies.renewals());
            }
            requireLastManagementHolder(source, dest);
            String actor = actors.current().subject();
            long movedSystem = systemAssignments.replaceAssignments(
                    source.getRoleId(), dest.getRoleId(), actor);
            long movedWorking = roleImpact.replaceWorkingAssignments(
                    source.getRoleId(), dest.getRoleId(), actors.current().membershipId());
            entityManager.flush();
            entityManager.clear();
            var recount = roleImpact.countRetirementDependencies(source.getRoleId());
            long remaining = recount.working() + recount.invitations()
                    + recount.renewals() + recount.legacyLinks();
            if (remaining > 0) {
                throw conflict("ROLE_IN_USE:" + remaining);
            }
            BusinessRoles lockedSource = lockCatalogueRole(source.getRoleId());
            String beforeStatus = lockedSource.getStatus();
            lockedSource.setStatus("INACTIVE");
            entityManager.flush();
            Map<String, Object> after = new TreeMap<>();
            after.put("code", lockedSource.getCode());
            after.put("status", "INACTIVE");
            after.put("replacementRoleId", dest.getRoleId());
            after.put("replacementCode", dest.getCode());
            after.put("movedSystemAssignments", movedSystem);
            after.put("movedWorkingAssignments", movedWorking);
            audit("SYSTEM_CATALOGUE_ROLE_REPLACED_AND_INACTIVATED", lockedSource.getRoleId(), null,
                    Map.of("code", lockedSource.getCode(), "status", beforeStatus), after);
            return roleResponse(lockedSource, List.of());
        });
    }

    /** Subject Keycloak của System Member để dựng fence; không thấy thì dùng memberId. */
    private String systemSubject(String memberId) {
        try {
            return systemMemberships.activeByMembershipId(UUID.fromString(memberId))
                    .map(view -> view.keycloakUserId()).orElse(memberId);
        } catch (IllegalArgumentException ex) {
            return memberId;
        }
    }

    /**
     * Chặn cứng tự khóa toàn hệ thống: nguồn chứa SYSTEM_ROLE_MANAGEMENT,
     * đích không chứa, và sau chuyển không còn holder ACTIVE nào khác giữ
     * permission này thì 409. Còn holder khác thì cho qua (UI cảnh báo).
     */
    private void requireLastManagementHolder(BusinessRoles source, BusinessRoles dest) {
        if (!activePermissionCodes(source.getRoleId()).contains("SYSTEM_ROLE_MANAGEMENT")
                || activePermissionCodes(dest.getRoleId()).contains("SYSTEM_ROLE_MANAGEMENT")) {
            return;
        }
        boolean otherHolder = roles.findAll().stream()
                .filter(role -> "SYSTEM".equals(role.getRoleScope())
                        && "ACTIVE".equals(role.getStatus())
                        && !role.getRoleId().equals(source.getRoleId()))
                .anyMatch(role -> activePermissionCodes(role.getRoleId())
                        .contains("SYSTEM_ROLE_MANAGEMENT")
                        && systemAssignments.countActiveAssignments(role.getRoleId()) > 0);
        if (!otherHolder) {
            throw conflict("SYSTEM_ROLE_MANAGEMENT_LAST_HOLDER");
        }
    }

    /** Tạo permission catalogue; phân loại cấp quyền do admin chọn tường minh. */
    @Transactional
    public PermissionsResponse createPermission(CreatePermissionRequest request) {
        requireSystemActor();
        String code = requireCode(request == null ? null : request.code());
        if (permissions.findByCode(code).isPresent()) {
            throw conflict("PERMISSION_CODE_EXISTS");
        }
        PermissionScope scope = requirePermissionScope(request.permissionScope());
        String resource = requireText(request.resource(), "PERMISSION_RESOURCE_REQUIRED");
        Permissions permission = Permissions.builder()
                .code(code)
                .serviceCode(request.serviceCode() == null || request.serviceCode().isBlank()
                        ? resource.toUpperCase(Locale.ROOT) : request.serviceCode().trim())
                .resource(resource)
                .action(requireText(request.action(), "PERMISSION_ACTION_REQUIRED"))
                .permissionScope(scope)
                // SYSTEM chỉ cấp trong hệ thống; cấp khách hàng mặc định
                // REDELEGABLE như permission nghiệp vụ đã seed, admin đổi
                // phân loại ở đợt quản trị phân loại riêng nếu cần chặt hơn.
                .grantClassification(requireGrantClassification(scope, request.grantClassification()))
                .delegable("REDELEGABLE".equals(
                        requireGrantClassification(scope, request.grantClassification())))
                .description(request.description() == null ? "" : request.description().trim())
                .status(RoleStatus.ACTIVE)
                .build();
        permissions.saveAndFlush(permission);
        audit("SYSTEM_CATALOGUE_PERMISSION_CREATED", null, permission.getPermissionId(),
                Map.of(), permissionState(permission));
        return permissionResponse(permission);
    }

    /** Sửa resource/action/mô tả/phân loại; mã và scope bất biến, khóa dòng + version. */
    @Transactional
    public PermissionsResponse updatePermission(String permissionId, UpdatePermissionRequest request) {
        requireSystemActor();
        Permissions permission = lockPermission(permissionId);
        requireNotSystemAdminPermission(permission);
        requirePermissionVersion(permission, request == null ? null : request.expectedVersion());
        Map<String, Object> before = permissionState(permission);
        permission.setResource(requireText(request.resource(), "PERMISSION_RESOURCE_REQUIRED"));
        permission.setAction(requireText(request.action(), "PERMISSION_ACTION_REQUIRED"));
        String classification = requireGrantClassification(permission.getPermissionScope(),
                request.grantClassification());
        permission.setGrantClassification(classification);
        permission.setDelegable("REDELEGABLE".equals(classification));
        permission.setDescription(request.description() == null ? "" : request.description().trim());
        entityManager.flush();
        audit("SYSTEM_CATALOGUE_PERMISSION_UPDATED", null, permission.getPermissionId(),
                before, permissionState(permission));
        return permissionResponse(permission);
    }

    /** Chuyển trạng thái permission; INACTIVE bị chặn khi role còn chứa nó. */
    @Transactional
    public PermissionsResponse changePermissionStatus(String permissionId, String status,
            Long expectedVersion) {
        requireSystemActor();
        Permissions permission = lockPermission(permissionId);
        requireNotSystemAdminPermission(permission);
        requirePermissionVersion(permission, expectedVersion);
        RoleStatus target = RoleStatus.valueOf(requireStatus(status));
        String beforeStatus = permission.getStatus().name();
        if (target == RoleStatus.INACTIVE && permission.getStatus() != RoleStatus.INACTIVE) {
            long usedBy = permissions.countActiveRoleLinks(permission.getPermissionId());
            if (usedBy > 0) {
                throw conflict("PERMISSION_IN_USE:" + usedBy);
            }
        }
        permission.setStatus(target);
        entityManager.flush();
        audit("SYSTEM_CATALOGUE_PERMISSION_STATUS_CHANGED", null, permission.getPermissionId(),
                Map.of("code", permission.getCode(), "status", beforeStatus),
                Map.of("code", permission.getCode(), "status", target.name()));
        return permissionResponse(permission);
    }

    /** Permission đang gắn active vào role, gồm cả permission INACTIVE. */
    private List<Permissions> linkedPermissions(String roleId) {
        return permissions.findLinksForRole(roleId).stream()
                .filter(RolePermissionsAssignment::isActive)
                .map(link -> permissions.findById(link.getPermissionId()).orElse(null))
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    private Map<String, Object> roleState(BusinessRoles role, List<Permissions> linked) {
        Map<String, Object> state = new TreeMap<>();
        state.put("code", role.getCode());
        state.put("name", role.getName());
        state.put("roleScope", role.getRoleScope());
        state.put("status", role.getStatus());
        state.put("permissionCodes", linked.stream()
                .map(p -> p.getCode() + ":" + p.getStatus().name()).sorted().toList());
        return state;
    }

    private Map<String, Object> permissionState(Permissions permission) {
        Map<String, Object> state = new TreeMap<>();
        state.put("code", permission.getCode());
        state.put("resource", permission.getResource());
        state.put("action", permission.getAction());
        state.put("permissionScope", String.valueOf(permission.getPermissionScope()));
        state.put("grantClassification", String.valueOf(permission.getGrantClassification()));
        state.put("status", permission.getStatus().name());
        return state;
    }

    /** Audit tối thiểu cùng transaction: actor, đối tượng, trước-sau, thời điểm. */
    private void audit(String action, String roleId, String permissionId,
            Map<String, Object> before, Map<String, Object> after) {
        CurrentActorContext actor = actors.current();
        try {
            audits.save(RoleChangeAudit.builder()
                    .actorMembershipId(actor == null ? null : actor.membershipId())
                    .actorIdentityId(actor == null ? null : actor.subject())
                    .actorKind("SYSTEM_MEMBERSHIP")
                    .roleId(roleId).permissionId(permissionId).action(action)
                    .beforeState(mapper.writeValueAsString(before))
                    .afterState(mapper.writeValueAsString(after))
                    .correlationId(UUID.randomUUID().toString())
                    .createdAt(Instant.now()).build());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("SYSTEM_CATALOGUE_AUDIT_SERIALIZATION_FAILED", ex);
        }
    }

    private void link(String roleId, String permissionId) {
        RolePermissionsAssignment assignment = new RolePermissionsAssignment();
        assignment.setRolePermissionId(UUID.randomUUID().toString());
        assignment.setRoleId(roleId);
        assignment.setPermissionId(permissionId);
        assignment.setCreatedAt(LocalDateTime.now());
        assignment.setCreatedBy(actors.current().subject());
        assignment.setActive(true);
        entityManager.persist(assignment);
    }

    private List<Permissions> validatePermissions(String roleScope, List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return List.of();
        }
        return codes.stream().map(String::trim).distinct().map(code -> {
            Permissions permission = permissions.findByCode(code)
                    .orElseThrow(() -> invalid("PERMISSION_NOT_FOUND:" + code));
            if (permission.getStatus() != RoleStatus.ACTIVE) {
                throw invalid("PERMISSION_INACTIVE:" + code);
            }
            boolean systemRole = "SYSTEM".equals(roleScope);
            // V5_148: role hệ thống được giữ full machine.* kể cả mã scope
            // MERCHANT/SERVICE_ONLY; ngoài AI vẫn giữ nguyên trần scope cũ.
            // Trần grant theo actor (requireGrantCeiling) không đổi.
            boolean machinePermission = permission.getCode() != null
                    && permission.getCode().startsWith("machine.");
            boolean fits = systemRole
                    ? machinePermission
                            || (permission.getPermissionScope() == PermissionScope.SYSTEM
                                    && "SYSTEM_ONLY".equals(permission.getGrantClassification()))
                    : CUSTOMER_SCOPES.contains(permission.getPermissionScope())
                            && !"SYSTEM_ONLY".equals(permission.getGrantClassification());
            if (!fits) {
                throw invalid("PERMISSION_SCOPE_MISMATCH:" + code);
            }
            return permission;
        }).toList();
    }

    /**
     * Role mẫu onboarding tra cứu cứng theo mã: V2_MERCHANT_OWNER
     * (lockSystemMerchantOwnerRole) và role chủ Group cấu hình
     * app.authorization.group-owner-role-code (mặc định GROUP_OWNER,
     * lockSystemGroupOwnerRoleForSetup). Ngừng dùng, kể cả kèm thay thế,
     * sẽ làm gãy setup Merchant/Group mới nên chặn 409.
     */
    private void requireNotOnboardingRole(BusinessRoles role) {
        String code = role.getCode() == null ? "" : role.getCode().trim();
        boolean required = "V2_MERCHANT_OWNER".equalsIgnoreCase(code)
                || (groupOwnerRoleCode != null && !groupOwnerRoleCode.isBlank()
                        && code.equalsIgnoreCase(groupOwnerRoleCode.trim()));
        if (required) {
            throw conflict("ROLE_REQUIRED_FOR_ONBOARDING:" + code);
        }
    }

    private BusinessRoles lockCatalogueRole(String roleId) {
        BusinessRoles role = roles.lockById(roleId == null ? "" : roleId.trim())
                .orElseThrow(() -> new BusinessException("ROLE_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!"SYSTEM".equals(role.getOwnerScope()) || role.getOwnerId() != null) {
            throw new BusinessException("ROLE_NOT_SYSTEM_CATALOGUE", HttpStatus.FORBIDDEN);
        }
        // NGOẠI LỆ BẢO MẬT CỦA OWNER: hệ thống phân loại công việc bằng
        // permission, riêng role cao nhất SYSTEM_ADMIN khóa cứng theo
        // người đang giữ role này. Đây là quyết định bảo mật có chủ đích,
        // không phải logic sót lại; không tự ý gỡ khi refactor.
        if ("SYSTEM_ADMIN".equals(role.getCode()) && !actorHoldsSystemAdminRole()) {
            throw new BusinessException("SYSTEM_ADMIN_ROLE_PROTECTED", HttpStatus.FORBIDDEN);
        }
        return role;
    }

    private Permissions lockPermission(String permissionId) {
        return permissions.lockById(permissionId == null ? "" : permissionId.trim())
                .orElseThrow(() -> new BusinessException("PERMISSION_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    /**
     * Trần quyền cho role scope SYSTEM: actor không giữ SYSTEM_ADMIN chỉ
     * được gắn permission hệ thống chính mình đang giữ hiệu lực, và không
     * được mới gắn SYSTEM_ROLE_MANAGEMENT (kể cả khi đang giữ nó qua role
     * cấp thấp hơn, tránh nhân bản quyền quản trị catalogue). Khi sửa,
     * SYSTEM_ROLE_MANAGEMENT đã gắn sẵn từ trước thì giữ nguyên được.
     * Role scope khách hàng bỏ qua: catalogue mẫu không cấp quyền SYSTEM.
     */
    private void requireGrantCeiling(String roleScope, List<Permissions> granted,
            Set<String> existingActiveCodes) {
        if (!"SYSTEM".equals(roleScope) || actorHoldsSystemAdminRole()) {
            return;
        }
        Set<String> actorCodes = actorEffectiveSystemPermissionCodes();
        for (Permissions permission : granted) {
            if ("SYSTEM_ROLE_MANAGEMENT".equals(permission.getCode())
                    && !existingActiveCodes.contains(permission.getCode())) {
                throw new BusinessException("PERMISSION_CEILING_EXCEEDED:SYSTEM_ROLE_MANAGEMENT",
                        HttpStatus.FORBIDDEN);
            }
            if (!actorCodes.contains(permission.getCode())) {
                throw new BusinessException("PERMISSION_CEILING_EXCEEDED:" + permission.getCode(),
                        HttpStatus.FORBIDDEN);
            }
        }
    }

    /** Permission hệ thống actor đang giữ hiệu lực qua các System Role ACTIVE. */
    private Set<String> actorEffectiveSystemPermissionCodes() {
        CurrentActorContext actor = actors.current();
        if (actor == null || actor.membershipId() == null) {
            return Set.of();
        }
        return systemAssignments.activeRoleIds(actor.membershipId()).stream()
                .map(roleId -> roles.findById(roleId).orElse(null))
                .filter(role -> role != null && "SYSTEM".equals(role.getRoleScope())
                        && "SYSTEM".equals(role.getOwnerScope())
                        && "ACTIVE".equals(role.getStatus()))
                .flatMap(role -> activePermissionCodes(role.getRoleId()).stream())
                .collect(Collectors.toSet());
    }

    /** Mã permission đang gắn active vào một role và còn ACTIVE. */
    private Set<String> activePermissionCodes(String roleId) {
        return permissions.findLinksForRole(roleId).stream()
                .filter(RolePermissionsAssignment::isActive)
                .map(link -> permissions.findById(link.getPermissionId()).orElse(null))
                .filter(permission -> permission != null
                        && permission.getStatus() == RoleStatus.ACTIVE)
                .map(Permissions::getCode)
                .collect(Collectors.toSet());
    }

    /**
     * Permission đang gắn cho SYSTEM_ADMIN: chỉ người giữ SYSTEM_ADMIN mới
     * sửa phân loại/resource/action hoặc ngừng dùng, tránh admin cấp thấp
     * làm tê liệt quyền quản trị cao nhất.
     */
    private void requireNotSystemAdminPermission(Permissions permission) {
        if (actorHoldsSystemAdminRole()) {
            return;
        }
        boolean linkedToSystemAdmin = roles.findByCodeAndRoleScope("SYSTEM_ADMIN", "SYSTEM")
                .map(adminRole -> permissions.findLinksForRole(adminRole.getRoleId()).stream()
                        .anyMatch(link -> link.isActive()
                                && permission.getPermissionId().equals(link.getPermissionId())))
                .orElse(false);
        if (linkedToSystemAdmin) {
            throw new BusinessException("SYSTEM_ADMIN_PERMISSION_PROTECTED", HttpStatus.FORBIDDEN);
        }
    }

    private boolean actorHoldsSystemAdminRole() {
        CurrentActorContext actor = actors.current();
        if (actor == null || actor.membershipId() == null) {
            return false;
        }
        return systemAssignments.activeRoleIds(actor.membershipId()).stream()
                .map(roleId -> roles.findById(roleId).orElse(null))
                .anyMatch(role -> role != null && "SYSTEM_ADMIN".equals(role.getCode())
                        && "ACTIVE".equals(role.getStatus()));
    }

    private void requireSystemActor() {
        CurrentActorContext actor = actors.current();
        if (actor == null || !"SYSTEM".equals(actor.membershipScope())) {
            throw new BusinessException("SYSTEM_PERMISSION_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    /**
     * Phân loại cấp quyền bắt buộc admin chọn, không tự gán: scope SYSTEM
     * chỉ SYSTEM_ONLY; scope nghiệp vụ chọn REDELEGABLE/PROTECTED/
     * SERVICE_ONLY, không được SYSTEM_ONLY.
     */
    private String requireGrantClassification(PermissionScope scope, String classification) {
        String value = classification == null ? "" : classification.trim().toUpperCase(Locale.ROOT);
        boolean valid = scope == PermissionScope.SYSTEM
                ? "SYSTEM_ONLY".equals(value)
                : Set.of("REDELEGABLE", "PROTECTED", "SERVICE_ONLY").contains(value);
        if (!valid) {
            throw invalid("GRANT_CLASSIFICATION_INVALID");
        }
        return value;
    }

    private void requirePermissionVersion(Permissions permission, Long expectedVersion) {
        if (expectedVersion == null || !expectedVersion.equals(permission.getVersion())) {
            throw conflict("PERMISSION_VERSION_CONFLICT");
        }
    }

    private void requireVersion(BusinessRoles role, Long expectedVersion) {
        if (expectedVersion == null || !expectedVersion.equals(role.getVersion())) {
            throw conflict("ROLE_VERSION_CONFLICT");
        }
    }

    private String requireCode(String code) {
        String value = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("[A-Z][A-Z0-9_]{2,63}")) {
            throw invalid("CODE_INVALID");
        }
        return value;
    }

    private String requireRoleScope(String scope) {
        String value = scope == null ? "" : scope.trim().toUpperCase(Locale.ROOT);
        if (!ROLE_SCOPES.contains(value)) {
            throw invalid("ROLE_SCOPE_INVALID");
        }
        return value;
    }

    private PermissionScope requirePermissionScope(String scope) {
        try {
            return PermissionScope.valueOf(scope == null ? "" : scope.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw invalid("PERMISSION_SCOPE_INVALID");
        }
    }

    private String requireStatus(String status) {
        String value = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(value) && !"INACTIVE".equals(value)) {
            throw invalid("STATUS_INVALID");
        }
        return value;
    }

    private String requireText(String value, String error) {
        if (value == null || value.isBlank()) {
            throw invalid(error);
        }
        return value.trim();
    }

    private BusinessRolesResponse roleResponse(BusinessRoles role, List<Permissions> granted) {
        BusinessRolesResponse response = new BusinessRolesResponse();
        response.setRoleId(role.getRoleId());
        response.setCode(role.getCode());
        response.setName(role.getName());
        response.setDescription(role.getDescription());
        response.setRoleScope(role.getRoleScope());
        response.setStatus(RoleStatus.valueOf(role.getStatus()));
        response.setVersion(role.getVersion());
        response.setPermissions(granted.stream().map(this::permissionResponse).toList());
        return response;
    }

    private PermissionsResponse permissionResponse(Permissions permission) {
        return PermissionsResponse.builder()
                .permissionId(permission.getPermissionId())
                .code(permission.getCode())
                .resource(permission.getResource())
                .action(permission.getAction())
                .permissionScope(permission.getPermissionScope())
                .description(permission.getDescription())
                .status(permission.getStatus().name())
                .grantClassification(permission.getGrantClassification())
                .version(permission.getVersion())
                .build();
    }

    private BusinessException invalid(String code) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST);
    }

    private BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }
}
