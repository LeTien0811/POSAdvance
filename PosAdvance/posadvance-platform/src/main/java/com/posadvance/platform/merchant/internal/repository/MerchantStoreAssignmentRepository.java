package com.posadvance.platform.merchant.internal.repository;
import com.posadvance.platform.merchant.internal.entity.MerchantStoreAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface MerchantStoreAssignmentRepository extends JpaRepository<MerchantStoreAssignment,String> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select b from MerchantStoreAssignment b where b.storeId=:storeId and b.status='ACTIVE'")
    List<MerchantStoreAssignment> lockActive(String storeId);
    boolean existsByStoreId(String storeId);
    List<MerchantStoreAssignment> findByStoreIdInAndStatus(java.util.Collection<String> storeIds, String status);
    List<MerchantStoreAssignment> findByStoreIdAndStatus(String storeId,String status);
    List<MerchantStoreAssignment> findByMerchantIdAndStatusOrderByStoreId(String merchantId, String status);
    List<MerchantStoreAssignment> findByMerchantIdInAndStatusOrderByStoreId(java.util.Collection<String> merchantIds, String status);
}
