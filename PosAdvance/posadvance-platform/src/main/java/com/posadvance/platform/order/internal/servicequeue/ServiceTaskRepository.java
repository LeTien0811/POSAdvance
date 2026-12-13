package com.posadvance.platform.order.internal.servicequeue;
import java.util.*; import org.springframework.data.jpa.repository.JpaRepository;
public interface ServiceTaskRepository extends JpaRepository<ServiceTask,UUID> {
    List<ServiceTask> findByMerchantIdAndStoreIdAndAssignedToAndStatusIn(String m,String s,String a,Collection<String> st);
    List<ServiceTask> findByMerchantIdAndStoreIdAndStatusIn(String m,String s,Collection<String> st);
    Optional<ServiceTask> findByIdAndMerchantId(UUID id,String merchantId);
    boolean existsByMerchantIdAndStatusIn(String merchantId,Collection<String> statuses);
}
