package com.posadvance.platform.order.internal.repository;

import com.posadvance.platform.order.internal.entity.OrderIdempotencyKey;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface OrderIdempotencyRepository extends JpaRepository<OrderIdempotencyKey, UUID> {

    Optional<OrderIdempotencyKey> findByMerchantIdAndOperationTypeAndIdempotencyKey(
            String merchantId,
            String operationType,
            String idempotencyKey
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT k FROM OrderIdempotencyKey k WHERE k.merchantId = :merchantId AND k.operationType = :operationType AND k.idempotencyKey = :idempotencyKey")
    Optional<OrderIdempotencyKey> findByMerchantIdAndOperationTypeAndIdempotencyKeyWithLock(
            @Param("merchantId") String merchantId,
            @Param("operationType") String operationType,
            @Param("idempotencyKey") String idempotencyKey
    );

    @Modifying(clearAutomatically = true)
    @Query("UPDATE OrderIdempotencyKey k SET k.orderId = :orderId, k.updatedAt = CURRENT_TIMESTAMP WHERE k.merchantId = :merchantId AND k.operationType = :operationType AND k.idempotencyKey = :idempotencyKey")
    int updateOrderId(
            @Param("merchantId") String merchantId,
            @Param("operationType") String operationType,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("orderId") UUID orderId
    );

    @Modifying(clearAutomatically = true)
    @Query("UPDATE OrderIdempotencyKey k SET k.status = :status, k.responsePayload = :payload, k.responseStatus = :responseStatus, k.updatedAt = CURRENT_TIMESTAMP WHERE k.merchantId = :merchantId AND k.operationType = :operationType AND k.idempotencyKey = :idempotencyKey")
    int updateStatusAndPayload(
            @Param("merchantId") String merchantId,
            @Param("operationType") String operationType,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("status") String status,
            @Param("payload") String payload,
            @Param("responseStatus") int responseStatus
    );

    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE OrderIdempotencyKey k 
        SET k.orderId = :orderId, k.updatedAt = CURRENT_TIMESTAMP 
        WHERE k.merchantId = :merchantId 
          AND k.operationType = :operationType 
          AND k.idempotencyKey = :idempotencyKey
          AND (k.claimToken = :claimToken OR :claimToken IS NULL)
    """)
    int attachOrderIdWithFencing(
            @Param("merchantId") String merchantId,
            @Param("operationType") String operationType,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("orderId") UUID orderId,
            @Param("claimToken") String claimToken
    );

    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE OrderIdempotencyKey k 
        SET k.status = :status, k.responsePayload = :payload, k.responseStatus = :responseStatus, k.updatedAt = CURRENT_TIMESTAMP 
        WHERE k.merchantId = :merchantId 
          AND k.operationType = :operationType 
          AND k.idempotencyKey = :idempotencyKey
          AND (k.claimToken = :claimToken OR :claimToken IS NULL)
    """)
    int completeClaimWithFencing(
            @Param("merchantId") String merchantId,
            @Param("operationType") String operationType,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("status") String status,
            @Param("payload") String payload,
            @Param("responseStatus") int responseStatus,
            @Param("claimToken") String claimToken
    );

    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE OrderIdempotencyKey k 
        SET k.status = 'IN_PROGRESS', 
            k.claimToken = :newClaimToken, 
            k.generation = k.generation + 1, 
            k.updatedAt = CURRENT_TIMESTAMP 
        WHERE k.merchantId = :merchantId 
          AND k.operationType = :operationType 
          AND k.idempotencyKey = :idempotencyKey 
          AND k.status = 'IN_PROGRESS' 
          AND k.orderId IS NULL 
          AND k.updatedAt < :threshold
    """)
    int atomicReclaimExpiredClaim(
            @Param("merchantId") String merchantId,
            @Param("operationType") String operationType,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("newClaimToken") String newClaimToken,
            @Param("threshold") java.time.LocalDateTime threshold
    );
}
