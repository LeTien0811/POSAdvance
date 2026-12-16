package com.posadvance.platform.order.internal.repository;

import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

    Optional<Order> findByOrderCode(String orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdWithLock(@Param("id") UUID id);

    @Query("SELECT o FROM Order o WHERE o.merchantId = :merchantId ORDER BY o.createdAt DESC")
    List<Order> findTop5ByMerchantIdOrderByCreatedAtDesc(@Param("merchantId") String merchantId, Pageable pageable);

    @Query("SELECT COUNT(o) FROM Order o WHERE o.merchantId = :merchantId AND o.status = :status")
    long countByMerchantIdAndStatus(@Param("merchantId") String merchantId, @Param("status") OrderStatus status);

    @Query("SELECT MAX(o.totalAmount) FROM Order o WHERE o.merchantId = :merchantId AND o.createdAt >= :startDate")
    BigDecimal findMaxTotalAmountInMonth(@Param("merchantId") String merchantId, @Param("startDate") LocalDateTime startDate);

    @Query("SELECT o FROM Order o WHERE o.merchantId = :merchantId AND o.storeId = :storeId ORDER BY o.createdAt DESC")
    List<Order> findTop5ByMerchantIdAndStoreIdOrderByCreatedAtDesc(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            Pageable pageable);

    @Query("SELECT COUNT(o) FROM Order o WHERE o.merchantId = :merchantId AND o.storeId = :storeId AND o.status = :status")
    long countByMerchantIdAndStoreIdAndStatus(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("status") OrderStatus status);

    @Query("SELECT MAX(o.totalAmount) FROM Order o WHERE o.merchantId = :merchantId AND o.storeId = :storeId AND o.createdAt >= :startDate")
    BigDecimal findMaxTotalAmountInMonthByStore(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("startDate") LocalDateTime startDate);

    List<Order> findByStatusAndCreatedAtBefore(OrderStatus status, LocalDateTime time);

    List<Order> findByStatusInAndCreatedAtBefore(java.util.Collection<OrderStatus> statuses, LocalDateTime time);

    List<Order> findByMerchantIdOrderByCreatedAtDesc(String merchantId);

    List<Order> findByMerchantIdAndStoreIdOrderByCreatedAtDesc(String merchantId, String storeId);

    @Query("SELECT o FROM Order o WHERE o.storeId IN :storeIds AND o.status = :status ORDER BY o.createdAt DESC")
    List<Order> findRecentByStoreIdsAndStatus(
            @Param("storeIds") java.util.Collection<String> storeIds,
            @Param("status") OrderStatus status,
            Pageable pageable);
}
