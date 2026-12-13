package com.posadvance.platform.price.internal.repository;

import com.posadvance.platform.price.internal.entity.PromotionClaim;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PromotionClaimRepository extends JpaRepository<PromotionClaim, String> {
    Optional<PromotionClaim> findByPromotionIdAndSourceTypeAndSourceId(
            String promotionId, String sourceType, String sourceId);

    List<PromotionClaim> findByMerchantIdAndSourceTypeAndSourceId(
            String merchantId, String sourceType, String sourceId);

    /** Khóa hàng claim khi release để hai return đồng thời không release vượt claim. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from PromotionClaim c where c.id = :id and c.merchantId = :merchantId")
    Optional<PromotionClaim> findByIdAndMerchantIdForUpdate(
            @Param("id") String id, @Param("merchantId") String merchantId);
}
