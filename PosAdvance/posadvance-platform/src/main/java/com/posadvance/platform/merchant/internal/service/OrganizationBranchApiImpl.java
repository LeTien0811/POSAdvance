package com.posadvance.platform.merchant.internal.service;

import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.merchant.internal.repository.MerchantGroupAssignmentRepository;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizationBranchApiImpl implements OrganizationBranchApi {
    private final MerchantQueryApi merchants;
    private final MerchantStoreAssignmentApi bindings;
    private final MerchantGroupAssignmentRepository groupBindings;
    private final GroupQueryApi groups;
    private final StoreQueryApi stores;

    @Override
    public Optional<Branch> findActiveMerchantBranch(String merchantId) {
        if (merchantId == null || merchantId.isBlank()
                || merchants.findById(merchantId).filter(merchant -> merchant.isActive()).isEmpty()) return Optional.empty();
        var group = merchants.findGroupId(merchantId);
        if (group.isPresent() && groups.findById(group.get()).filter(g -> "ACTIVE".equals(g.status())).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Branch(group.orElse(null), merchantId, null));
    }

    @Override
    public Optional<Branch> findActiveStoreBranch(String storeId) {
        if (storeId == null || storeId.isBlank() || stores.findStatus(storeId) != StoreStatus.ACTIVE) return Optional.empty();
        var binding = bindings.findActiveAssignmentByStoreId(storeId);
        if (binding.isEmpty()) return Optional.empty();
        return findActiveMerchantBranch(binding.get().merchantId())
                .map(branch -> new Branch(branch.groupId(), branch.merchantId(), storeId));
    }

    @Override
    public List<String> findActiveMerchantIdsInGroup(String groupId) {
        if (groupId == null || groups.findById(groupId).filter(group -> "ACTIVE".equals(group.status())).isEmpty()) {
            return List.of();
        }
        // Binding ACTIVE is not enough: a suspended Merchant is not an active branch (DEC-02).
        return groupBindings.findActiveMerchantIds(groupId).stream()
                .filter(id -> merchants.findById(id).filter(merchant -> merchant.isActive()).isPresent())
                .toList();
    }

    @Override
    public List<String> findActiveStoreIdsInMerchant(String merchantId) {
        if (findActiveMerchantBranch(merchantId).isEmpty()) {
            return List.of();
        }
        return bindings.findActiveAssignmentsForMerchant(merchantId).stream()
                .map(MerchantStoreAssignmentApi.Binding::storeId)
                .filter(storeId -> findActiveStoreBranch(storeId).isPresent())
                .toList();
    }
}
