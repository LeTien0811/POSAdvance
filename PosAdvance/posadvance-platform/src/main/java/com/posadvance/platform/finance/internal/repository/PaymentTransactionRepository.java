package com.posadvance.platform.finance.internal.repository;

import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID>, JpaSpecificationExecutor<PaymentTransaction> {

    // Scalar re-read under the Order lock avoids a stale first-level entity status after waiting.
    @Query("SELECT p.status FROM PaymentTransaction p WHERE p.id = :id")
    Optional<String> findCurrentStatusById(@Param("id") UUID id);

    Optional<PaymentTransaction> findByPayosOrderCode(Long payosOrderCode);

    Optional<PaymentTransaction> findByOrderId(String orderId);

    Optional<PaymentTransaction> findByAllocationId(UUID allocationId);

    List<PaymentTransaction> findByOrderIdIn(Collection<String> orderIds);

    Page<PaymentTransaction> findByStoreId(String storeId, Pageable pageable);

    Page<PaymentTransaction> findByStoreIdIn(Collection<String> storeIds, Pageable pageable);

    default Page<PaymentTransaction> findByStoreID(String storeID, Pageable pageable) {
        return findByStoreId(storeID, pageable);
    }

    @Query("SELECT SUM(p.amount) FROM PaymentTransaction p WHERE p.storeId = :storeId AND p.status = 'SUCCESS' AND p.createdAt >= :startDate")
    BigDecimal sumSuccessfulAmountByStoreIdSince(@Param("storeId") String storeId,
                                                @Param("startDate") Timestamp startDate);

    default BigDecimal sumSuccessfulAmountByStoreIdSinceLegacy(String storeID, Timestamp startDate) {
        return sumSuccessfulAmountByStoreIdSince(storeID, startDate);
    }

    @Query("SELECT SUM(p.amount) FROM PaymentTransaction p WHERE p.storeId = :storeId AND p.status = 'SUCCESS'")
    BigDecimal sumSuccessfulAmountByStoreId(@Param("storeId") String storeId);

    @Query("SELECT COUNT(p) FROM PaymentTransaction p WHERE p.storeId = :storeId AND p.status = 'SUCCESS'")
    long countSuccessfulByStoreId(@Param("storeId") String storeId);

    @Query(value = "SELECT CAST(p.created_at AS DATE) as date, SUM(p.amount) as total " +
            "FROM finance_schema.payment_transactions p " +
            "WHERE p.store_id = :storeId AND p.status = 'SUCCESS' " +
            "AND p.created_at >= :startDate " +
            "GROUP BY CAST(p.created_at AS DATE) ORDER BY CAST(p.created_at AS DATE)", nativeQuery = true)
    List<Map<String, Object>> getIncomeByDay(@Param("storeId") String storeId,
                                            @Param("startDate") Timestamp startDate);

    @Query(value = "SELECT p.payment_method as method, SUM(p.amount) as total " +
            "FROM finance_schema.payment_transactions p " +
            "WHERE p.store_id = :storeId AND p.status = 'SUCCESS' " +
            "GROUP BY p.payment_method", nativeQuery = true)
    List<Map<String, Object>> getIncomeByPaymentMethod(@Param("storeId") String storeId);

    @Query("""
        SELECT p FROM PaymentTransaction p
        WHERE p.storeId IN :storeIds
          AND (:status IS NULL OR p.status = :status)
          AND (:paymentMethod IS NULL OR p.paymentMethod = :paymentMethod)
          AND (CAST(:startDate AS timestamp) IS NULL OR p.createdAt >= :startDate)
          AND (CAST(:endDate AS timestamp) IS NULL OR p.createdAt <= :endDate)
          AND (CAST(:search AS string) IS NULL OR LOWER(p.orderId) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
                            OR CAST(p.payosOrderCode AS string) LIKE CONCAT('%', CAST(:search AS string), '%'))
        ORDER BY p.createdAt DESC
    """)
    Page<PaymentTransaction> searchTransactions(
            @Param("storeIds") Collection<String> storeIds,
            @Param("status") String status,
            @Param("paymentMethod") String paymentMethod,
            @Param("startDate") Timestamp startDate,
            @Param("endDate") Timestamp endDate,
            @Param("search") String search,
            Pageable pageable);

    @Query("""
        SELECT p.storeId, p.status, COUNT(p), COALESCE(SUM(p.amount), 0)
        FROM PaymentTransaction p
        WHERE p.storeId IN :storeIds
          AND (CAST(:startDate AS timestamp) IS NULL OR p.createdAt >= :startDate)
          AND (CAST(:endDate AS timestamp) IS NULL OR p.createdAt <= :endDate)
        GROUP BY p.storeId, p.status
    """)
    List<Object[]> aggregateByStoreAndStatus(
            @Param("storeIds") Collection<String> storeIds,
            @Param("startDate") Timestamp startDate,
            @Param("endDate") Timestamp endDate);

    @Query("""
        SELECT p.paymentMethod, COUNT(p), COALESCE(SUM(p.amount), 0)
        FROM PaymentTransaction p
        WHERE p.storeId IN :storeIds
          AND p.status = 'SUCCESS'
          AND (CAST(:startDate AS timestamp) IS NULL OR p.createdAt >= :startDate)
          AND (CAST(:endDate AS timestamp) IS NULL OR p.createdAt <= :endDate)
        GROUP BY p.paymentMethod
    """)
    List<Object[]> aggregateSuccessfulByMethod(
            @Param("storeIds") Collection<String> storeIds,
            @Param("startDate") Timestamp startDate,
            @Param("endDate") Timestamp endDate);

    @Query(value = "SELECT CAST(p.created_at AS DATE) as date, SUM(p.amount) as total, COUNT(*) as count " +
            "FROM finance_schema.payment_transactions p " +
            "WHERE p.store_id IN :storeIds AND p.status = 'SUCCESS' " +
            "AND p.created_at >= :startDate AND (CAST(:endDate AS TIMESTAMP) IS NULL OR p.created_at <= :endDate) " +
            "GROUP BY CAST(p.created_at AS DATE) ORDER BY CAST(p.created_at AS DATE)", nativeQuery = true)
    List<Map<String, Object>> getIncomeByDayMultiStore(
            @Param("storeIds") Collection<String> storeIds,
            @Param("startDate") Timestamp startDate,
            @Param("endDate") Timestamp endDate);
}
