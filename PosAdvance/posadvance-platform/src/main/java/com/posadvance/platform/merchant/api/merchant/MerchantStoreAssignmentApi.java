package com.posadvance.platform.merchant.api.merchant;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface MerchantStoreAssignmentApi {
    record Binding(
        String assignmentId, 
        String merchantId, 
        String storeId, 
        long version) {
    }

    Binding createInitialAssignment(String merchantId, String storeId, String ownerAssignmentId);

    /** Caller phải khóa và kiểm tra STORE_MANAGEMENT trong cùng transaction trước khi gọi. */
    Binding createAssignment(String merchantId, String storeId, String membershipId);

    Optional<Binding> findActiveAssignmentByStoreId(String storeId);

    Map<String, Binding> findActiveAssignmentsByStoreIds(Collection<String> storeIds);

    default List<Binding> findActiveAssignmentsForMerchant(String merchantId) {
        return java.util.List.of();
    }

    List<Binding> findActiveAssignmentsForMerchants(Collection<String> merchantIds);

    Binding lockActiveBinding(String merchantId, String storeId);

    /**
     * Query API xác minh ownership: Store có đang gắn ACTIVE với đúng Merchant
     * hay không. Module khác phải gọi qua đây thay vì truy vấn trực tiếp
     * merchants_schema.* — Merchant là chủ sở hữu liên kết Merchant–Store.
     * Fail-closed khi thiếu định danh.
     */
    default boolean existsActiveStoreForMerchant(String merchantId, String storeId) {
        if (merchantId == null || merchantId.isBlank() || storeId == null || storeId.isBlank())
            return false;
        return findActiveAssignmentByStoreId(storeId)
                .map(b -> merchantId.equals(b.merchantId()))
                .orElse(false);
    }
}
