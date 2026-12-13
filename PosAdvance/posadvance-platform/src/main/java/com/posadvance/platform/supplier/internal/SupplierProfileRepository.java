package com.posadvance.platform.supplier.internal;
import java.util.*; import org.springframework.data.jpa.repository.JpaRepository;
public interface SupplierProfileRepository extends JpaRepository<SupplierProfile,UUID> {
    List<SupplierProfile> findByMerchantIdOrderByNameAsc(String merchantId);
    Optional<SupplierProfile> findByIdAndMerchantId(UUID id,String merchantId);
}
