package com.posadvance.platform.merchant.api.merchant;

import java.util.List;
import java.util.Optional;

/** Facts tổ chức nội bộ; caller phải kiểm tra actor và permission riêng. */
public interface OrganizationBranchApi {
    record Branch(String groupId, String merchantId, String storeId) {}
    Optional<Branch> findActiveMerchantBranch(String merchantId);
    Optional<Branch> findActiveStoreBranch(String storeId);
    List<String> findActiveMerchantIdsInGroup(String groupId);
    default List<String> findActiveStoreIdsInMerchant(String merchantId) {
        return List.of();
    }
}
