package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class WorkspaceAccessApiImpl implements WorkspaceAccessApi {
    private final CurrentActorContextProvider actors;
    private final MerchantStoreAssignmentApi bindings;
    private final AuthorizationApi authorization;
    private final OrganizationBranchApi branches;
    private final AuthorizationFenceApi fences;

    private BusinessException denied() {
        return new BusinessException("WORKSPACE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    @Override
    public void requireMerchant(CurrentActorContext actor, String merchantId, boolean write) {
        if (actor != null && actor.equals(actors.current()) && "GROUP".equals(actor.membershipScope())
                && actor.groupId() != null && merchantId != null) {
            var branch = branches.findActiveMerchantBranch(merchantId);
            if (branch.isPresent() && actor.groupId().equals(branch.get().groupId())
                    && (!write || merchantId.equals(actor.merchantId()))) return;
            throw denied();
        }
        if (actor == null || !actor.equals(actors.current()) || merchantId == null
                || branches.findActiveMerchantBranch(merchantId).isEmpty()
                || !merchantId.equals(actor.merchantId())
                || !("BUSINESS".equals(actor.membershipScope()) || "MERCHANT".equals(actor.membershipScope())
                        || (!write && "STORE".equals(actor.membershipScope())))) {
            throw denied();
        }
    }

    @Override
    public boolean canViewStore(CurrentActorContext actor, String storeId) {
        if (actor != null && actor.equals(actors.current()) && "GROUP".equals(actor.membershipScope())
                && actor.groupId() != null && storeId != null) {
            var branch = branches.findActiveStoreBranch(storeId);
            return branch.isPresent() && actor.groupId().equals(branch.get().groupId());
        }
        if (actor == null || !actor.equals(actors.current()) || actor.merchantId() == null || storeId == null
                || !("STORE".equals(actor.membershipScope()) || "MERCHANT".equals(actor.membershipScope())
                        || "BUSINESS".equals(actor.membershipScope())))
            return false;
        if ("STORE".equals(actor.membershipScope()) && !storeId.equals(actor.storeId()))
            return false;
        return branches.findActiveStoreBranch(storeId)
                .filter(branch -> actor.merchantId().equals(branch.merchantId())).isPresent();
    }

    @Override
    public List<String> visibleStoreIds(CurrentActorContext actor) {
        if (actor == null)
            throw denied();
        if ("GROUP".equals(actor.membershipScope())) {
            if (!actor.equals(actors.current()) || actor.groupId() == null) throw denied();
            var merchantIds = branches.findActiveMerchantIdsInGroup(actor.groupId());
            List<String> ids = new ArrayList<>();
            for (var binding : bindings.findActiveAssignmentsForMerchants(merchantIds)) {
                if (canViewStore(actor, binding.storeId())) ids.add(binding.storeId());
            }
            return List.copyOf(ids);
        }
        if ("STORE".equals(actor.membershipScope())) {
            if (canViewStore(actor, actor.storeId()))
                return List.of(actor.storeId());
            return List.of();
        }
        requireMerchant(actor, actor.merchantId(), true);
        List<String> ids = new ArrayList<>();
        for (var binding : bindings.findActiveAssignmentsForMerchant(actor.merchantId())) {
            if (canViewStore(actor, binding.storeId())) ids.add(binding.storeId());
        }
        return ids;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CurrentActorContext lockWrite(String action, String merchantId, String memberId, String storeId) {
        CurrentActorContext actor = actors.current();
        requireMerchant(actor, merchantId, false);
        if (memberId == null || !memberId.equals(actor.membershipId()) || actor.subject() == null
                || actor.membershipDomain() == null
                || !actor.subject().equals(SecurityUtils.requireAuthenticatedJwt().getSubject()))
            throw denied();
        if ("STORE".equals(actor.membershipScope()) && (storeId == null || !storeId.equals(actor.storeId()))) {
            throw denied();
        }
        return fences.within(merchantId, storeId, List.of(actor), List.of(), List.of(), () -> {
            if (storeId != null && !canViewStore(actor, storeId)) throw denied();
            var decision = authorization.lockAndAuthorize(action, actor.storeId(), actor.subject());
            if (decision == null || !decision.isAllowed() || !merchantId.equals(decision.merchantId())
                    || !memberId.equals(decision.membershipId())) throw denied();
            return actor;
        });
    }
}
