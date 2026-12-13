package com.posadvance.platform.price.internal.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import com.posadvance.platform.price.internal.entity.PriceAdoption;

import java.util.Optional;

public interface PriceAdoptionRepository extends JpaRepository<PriceAdoption,String> {
    boolean existsByMerchantIdAndTargetStoreIdAndMerchantProductId(String merchantId,String targetStoreId,String merchantProductId);
    boolean existsByLocalPriceId(String localPriceId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from PriceAdoption a where a.id=:id and a.merchantId=:merchant and a.targetStoreId=:store")
    Optional<PriceAdoption> lockTarget(@Param("id") String id,@Param("merchant") String merchant,@Param("store") String store);
}
