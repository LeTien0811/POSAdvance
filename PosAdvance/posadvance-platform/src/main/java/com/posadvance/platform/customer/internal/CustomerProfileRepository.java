package com.posadvance.platform.customer.internal;
import java.util.*; import org.springframework.data.jpa.repository.JpaRepository;
public interface CustomerProfileRepository extends JpaRepository<CustomerProfile,UUID> {
    List<CustomerProfile> findByMerchantIdAndNormalizedNameAndNormalizedPhone(String m,String n,String p);
    List<CustomerProfile> findByMerchantIdAndNormalizedPhone(String m,String p);
    boolean existsByIdAndMerchantId(UUID id,String merchantId);
}
