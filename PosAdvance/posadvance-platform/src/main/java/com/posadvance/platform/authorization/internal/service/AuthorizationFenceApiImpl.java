package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AuthorizationFenceApiImpl implements AuthorizationFenceApi {
    private final MerchantQueryApi merchants;
    private final StoreQueryApi stores;
    private final MerchantStoreAssignmentApi bindings;
    private final MemberContextApi members;
    private final BusinessRoleRepository roles;
    private final OrganizationBranchApi branches;
    private final GroupQueryApi groups;
    private final RbacPolicy policy;
    private final PermissionRepository permissions;
    private final ObjectProvider<NativeIdentityFenceApi> identities;
    private final EntityManager entityManager;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T within(String merchant, String store, List<CurrentActorContext> actors,
            List<String> roleIds, List<String> permissionIds, Supplier<T> body) {
        return withinMany(merchant, store == null ? List.of() : List.of(store), actors, roleIds, permissionIds, body);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T withinMany(String merchant, List<String> stores, List<CurrentActorContext> actors,
            List<String> roleIds, List<String> permissionIds, Supplier<T> body) {
        return withinMany(merchant, stores, actors, roleIds, permissionIds, List.of(), body);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T withinMany(String merchant, List<String> storeIds, List<CurrentActorContext> actors,
            List<String> roleIds, List<String> permissionIds, List<String> identityUsers, Supplier<T> body) {
        if (merchant == null || merchant.isBlank() || storeIds == null || actors == null || roleIds == null
                || permissionIds == null || identityUsers == null || body == null)
            throw denied();
        if (!identityUsers.isEmpty()) {
            NativeIdentityFenceApi fence = identities.getIfAvailable();
            if (fence == null)
                throw new BusinessException("IDENTITY_FENCE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
            return fence.withinUsers(identityUsers,
                    () -> lockSources(merchant, storeIds, actors, roleIds, permissionIds, body));
        }
        return lockSources(merchant, storeIds, actors, roleIds, permissionIds, body);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T withinGroup(String groupId, List<CurrentActorContext> actors, List<String> roleIds,
            List<String> permissionIds, List<String> identityUsers, Supplier<T> body) {
        if (groupId == null || groupId.isBlank() || identityUsers == null || actors == null || actors.isEmpty()
                || roleIds == null || permissionIds == null || body == null) throw denied();
        Supplier<T> operation = () -> {
            if (!"ACTIVE".equals(groups.lockById(groupId).status())) throw denied();
            for (var actor : actors) {
                if (actor == null || !groupId.equals(actor.groupId()) || !"GROUP".equals(actor.membershipScope())
                        || actor.merchantId() != null || actor.storeId() != null || actor.membershipId() == null) throw denied();
            }
            return lockParticipants(null, groupId, actors, roleIds, permissionIds, body);
        };
        if (identityUsers.isEmpty()) return operation.get();
        var fence = identities.getIfAvailable();
        if (fence == null) throw denied();
        return fence.withinUsers(identityUsers, operation);
    }

    private <T> T lockSources(String merchant, List<String> storeIds, List<CurrentActorContext> actors,
            List<String> roleIds, List<String> permissionIds, Supplier<T> body) {
        // Thứ tự khóa tổ chức toàn cục: Group, Merchant, Store tăng dần.
        var branch = branches.findActiveMerchantBranch(merchant).orElseThrow(AuthorizationFenceApiImpl::denied);
        if (branch.groupId() != null && !"ACTIVE".equals(groups.lockById(branch.groupId()).status())) throw denied();
        merchants.lockActiveMerchant(merchant);
        TreeSet<String> orderedStores = new TreeSet<>(storeIds);
        for (CurrentActorContext actor : actors) {
            if (actor == null || !merchant.equals(actor.merchantId()) || actor.membershipId() == null)
                throw denied();
            if (actor.storeId() != null)
                orderedStores.add(actor.storeId());
        }
        for (String store : orderedStores)
            stores.lockActiveStore(store);
        for (String store : orderedStores)
            bindings.lockActiveBinding(merchant, store);

        return lockParticipants(merchant, branch.groupId(), actors, roleIds, permissionIds, body);
    }

    private <T> T lockParticipants(String merchant, String groupId, List<CurrentActorContext> actors,
            List<String> roleIds, List<String> permissionIds, Supplier<T> body) {
        List<CurrentActorContext> orderedActors = new ArrayList<>(actors);
        orderedActors.sort(Comparator.comparing(CurrentActorContext::membershipId));
        TreeSet<String> orderedRoles = new TreeSet<>(roleIds);
        for (CurrentActorContext actor : orderedActors)
            members.lockWorkflowMember(actor);
        for (CurrentActorContext actor : orderedActors) {
            var work = members.lockWorkflowWorking(actor).orElseThrow(AuthorizationFenceApiImpl::denied);
            var role = members.lockWorkflowActiveRoleId(actor).orElseThrow(AuthorizationFenceApiImpl::denied);
            if (!role.equals(work.roleId())) throw denied();
            orderedRoles.add(role);
        }
        TreeSet<String> orderedPermissions = new TreeSet<>(permissionIds);
        for (String roleId : orderedRoles) {
            var role = roles.lockById(roleId).orElseThrow(AuthorizationFenceApiImpl::denied);
            entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
            if (!"ACTIVE".equals(role.getStatus()) || !policy.validRoleOwner(role.isInitialRole(),
                    role.getOwnerScope(), role.getOwnerId(), merchant, groupId)) throw denied();
        }
        for (String roleId : orderedRoles) {
            for (var link : permissions.findLinksForRole(roleId)) {
                var locked = permissions.lockRolePermission(roleId, link.getPermissionId())
                        .orElseThrow(AuthorizationFenceApiImpl::denied);
                entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
                orderedPermissions.add(locked.getPermissionId());
            }
        }
        for (String id : orderedPermissions) {
            var permission = permissions.lockById(id).orElseThrow(AuthorizationFenceApiImpl::denied);
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
        }
        return body.get();
    }

    private static BusinessException denied() {
        return new BusinessException("AUTHORIZATION_FENCE_DENIED", HttpStatus.FORBIDDEN);
    }
}
