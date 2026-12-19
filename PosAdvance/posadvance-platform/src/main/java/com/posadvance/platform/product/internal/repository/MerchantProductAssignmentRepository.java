package com.posadvance.platform.product.internal.repository;

import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MerchantProductAssignmentRepository extends JpaRepository<MerchantProductAssignment, String> {

    boolean existsByMerchantIdAndProductId(String merchantId, String productId);

    Optional<MerchantProductAssignment> findByMerchantIdAndProductId(String merchantId, String productId);

    List<MerchantProductAssignment> findByMerchantId(String merchantId);

    List<MerchantProductAssignment> findByProductIdIn(Collection<String> productIds);

    boolean existsByMerchantIdAndSourceProductId(String merchantId, String sourceProductId);

    Optional<MerchantProductAssignment> findByMerchantIdAndSourceProductId(
            String merchantId, String sourceProductId);

    /** Khóa ghi assignment trong transaction caller để chốt tracking mode. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from MerchantProductAssignment a where a.merchantId = :merchantId and a.productId in :productIds")
    List<MerchantProductAssignment> lockByMerchantIdAndProductIdIn(
            @Param("merchantId") String merchantId,
            @Param("productIds") Collection<String> productIds);
}
