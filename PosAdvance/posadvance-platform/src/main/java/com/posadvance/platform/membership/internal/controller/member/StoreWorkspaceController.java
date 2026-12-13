package com.posadvance.platform.membership.internal.controller.member;

import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/memberships/workspaces/stores")
@RequiredArgsConstructor
public class StoreWorkspaceController {
    private final MemberContextApi contexts;
    private final BusinessRoleQueryApi roles;
    private final StoreQueryApi stores;

    public record StoreWorkspace(String merchantId, String storeId, String storeName,
            String membershipId, MembershipDomain membershipDomain) { }

    @GetMapping
    @Transactional(readOnly = true)
    public List<StoreWorkspace> currentStoreWorkspaces() {
        SecurityUtils.requireVerifiedEmail();
        try {
            var actor = contexts.initMemberContext();
            if (!actor.nativeStore() || !roles.isUsableForNativeStore(actor.roleId(), actor.merchantId())) {
                return List.of();
            }
            return stores.findStoreById(actor.storeId())
                    .filter(store -> store.status() == StoreStatus.ACTIVE)
                    .map(store -> List.of(new StoreWorkspace(actor.merchantId(), actor.storeId(), store.storeName(),
                            actor.membershipId(), MembershipDomain.STORE))).orElseGet(List::of);
        } catch (com.posadvance.platform.common.exception.BusinessException ex) {
            return List.of();
        }
    }
}
