package com.posadvance.platform.order.internal.salesreturn.repository;

import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCase;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ReturnCaseRepository extends JpaRepository<ReturnCase, UUID> {
    /** Scalar authorization/lock target. Do not put the mutable Case in the persistence context
     * before waiting for its parent Order lock: a concurrent payout may advance its @Version. */
    interface DisbursementScope {
        UUID getOrderId();
        String getMerchantId();
        String getStoreId();
    }
    @Query("SELECT r.orderId AS orderId, r.merchantId AS merchantId, r.storeId AS storeId FROM ReturnCase r WHERE r.id=:id")
    Optional<DisbursementScope> findDisbursementScope(@Param("id") UUID id);

    Optional<ReturnCase> findByReturnNo(String returnNo);

    Optional<ReturnCase> findByMerchantIdAndStoreIdAndRequestedByAndClientRequestId(
            String merchantId, String storeId, String requestedBy, String clientRequestId);

    Optional<ReturnCase> findByIdAndMerchantId(UUID id, String merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ReturnCase r WHERE r.id = :id")
    Optional<ReturnCase> findByIdWithLock(@Param("id") UUID id);

    Page<ReturnCase> findByMerchantIdAndStoreIdIn(String merchantId, java.util.Collection<String> storeIds, Pageable pageable);

    List<ReturnCase> findByOrderId(UUID orderId);

    Page<ReturnCase> findByMerchantIdAndStoreIdOrderByRequestedAtDesc(String merchantId, String storeId, Pageable pageable);

    Page<ReturnCase> findByMerchantIdOrderByRequestedAtDesc(String merchantId, Pageable pageable);
}
