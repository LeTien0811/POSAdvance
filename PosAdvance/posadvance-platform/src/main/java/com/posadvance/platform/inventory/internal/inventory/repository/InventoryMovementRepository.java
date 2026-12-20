package com.posadvance.platform.inventory.internal.inventory.repository;

import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface InventoryMovementRepository
              extends JpaRepository<InventoryMovement, String>, JpaSpecificationExecutor<InventoryMovement> {

       @Lock(LockModeType.PESSIMISTIC_WRITE)
       @Query("SELECT m FROM InventoryMovement m WHERE m.sourceType = 'POS_SALE' AND m.sourceId = :orderId "
               + "AND m.merchantId = :merchantId AND m.storeId = :storeId "
               + "AND m.movementType = com.posadvance.platform.inventory.internal.inventory.enums.MovementType.SALE "
               + "ORDER BY m.merchantProductId, m.id")
       List<InventoryMovement> lockOriginalSales(@Param("orderId") String orderId,
               @Param("merchantId") String merchantId, @Param("storeId") String storeId);

       Optional<InventoryMovement> findByIdempotencyKey(String idempotencyKey);

       boolean existsByIdempotencyKey(String idempotencyKey);

       List<InventoryMovement> findBySourceTypeAndSourceId(String sourceType, String sourceId);

       @Query("SELECT m FROM InventoryMovement m WHERE m.merchantId = :merchantId AND m.storeId = :storeId " +
                     "AND m.movementType = com.posadvance.platform.inventory.internal.inventory.enums.MovementType.SALE "
                     +
                     "AND m.occurredAt >= :startDateTime AND m.occurredAt < :endDateTime")
       List<InventoryMovement> findSaleMovementsByStoreAndDateRange(
                     @Param("merchantId") String merchantId,
                     @Param("storeId") String storeId,
                     @Param("startDateTime") LocalDateTime startDateTime,
                     @Param("endDateTime") LocalDateTime endDateTime);

       @Query("SELECT m FROM InventoryMovement m WHERE m.merchantId = :merchantId " +
                     "AND (:storeId IS NULL OR m.storeId = :storeId) " +
                     "AND (:productId IS NULL OR m.merchantProductId = :productId) " +
                     "AND m.occurredAt >= :fromDateTime AND m.occurredAt <= :toDateTime " +
                     "ORDER BY m.occurredAt ASC")
       List<InventoryMovement> findMovementsForReport(
                     @Param("merchantId") String merchantId,
                     @Param("storeId") String storeId,
                     @Param("productId") String productId,
                     @Param("fromDateTime") LocalDateTime fromDateTime,
                     @Param("toDateTime") LocalDateTime toDateTime);

       @Query("SELECT COALESCE(SUM(m.quantityDelta), 0) FROM InventoryMovement m WHERE m.merchantId = :merchantId " +
                     "AND m.storeId = :storeId AND m.merchantProductId = :productId " +
                     "AND m.occurredAt < :beforeDateTime")
       BigDecimal sumDeltaPriorTo(
                     @Param("merchantId") String merchantId,
                     @Param("storeId") String storeId,
                     @Param("productId") String productId,
                     @Param("beforeDateTime") LocalDateTime beforeDateTime);

       @Query("SELECT COALESCE(SUM(m.quantityDelta), 0) FROM InventoryMovement m WHERE m.merchantId = :merchantId " +
                     "AND m.storeId = :storeId AND m.merchantProductId = :productId")
       BigDecimal sumTotalDelta(
                     @Param("merchantId") String merchantId,
                     @Param("storeId") String storeId,
                     @Param("productId") String productId);

       @Query("SELECT m.merchantProductId, COALESCE(SUM(m.quantityDelta), 0), COUNT(m), " +
                     "SUM(CASE WHEN m.movementType = com.posadvance.platform.inventory.internal.inventory.enums.MovementType.OPENING_BALANCE THEN 1L ELSE 0L END) "
                     +
                     "FROM InventoryMovement m WHERE m.merchantId = :merchantId AND m.storeId = :storeId AND m.merchantProductId IN :productIds "
                     +
                     "GROUP BY m.merchantProductId")
       List<Object[]> aggregateMovementsForReconciliation(
                     @Param("merchantId") String merchantId,
                     @Param("storeId") String storeId,
                     @Param("productIds") java.util.Collection<String> productIds);

       // 6A-7 chot ngay: aggregate phia DB theo product + loai movement
       // trong cua so [start, end), moi loai movement (khong chi SALE),
       // loai movement da thuoc ban chot khac bang NOT EXISTS (khong tai
       // toan bo ID da chot ve Java). excludeCloseId = "" khi tao nhap moi.
       @Query("SELECT m.merchantProductId, m.movementType, COALESCE(SUM(m.quantityDelta), 0), "
                     + "COALESCE(SUM(CASE WHEN m.quantityDelta > 0 THEN m.quantityDelta ELSE 0 END), 0), "
                     + "COALESCE(SUM(CASE WHEN m.quantityDelta < 0 THEN -m.quantityDelta ELSE 0 END), 0), "
                     + "COUNT(m) FROM InventoryMovement m "
                     + "WHERE m.merchantId = :merchantId AND m.storeId = :storeId "
                     + "AND m.occurredAt >= :startDateTime AND m.occurredAt < :endDateTime "
                     + "AND NOT EXISTS (SELECT r FROM StockDailyCloseMovementRef r "
                     + "WHERE r.movementId = m.id AND r.dailyClose.id <> :excludeCloseId) "
                     + "GROUP BY m.merchantProductId, m.movementType "
                     + "ORDER BY m.merchantProductId, m.movementType")
       List<Object[]> aggregateDailyCloseWindow(@Param("merchantId") String merchantId,
                     @Param("storeId") String storeId,
                     @Param("startDateTime") LocalDateTime startDateTime,
                     @Param("endDateTime") LocalDateTime endDateTime,
                     @Param("excludeCloseId") String excludeCloseId);

       // 6A-7: ID movement trong cua so de dong dau tap da chot (chi cua
       // so ngay nay, khong phai toan bo lich su da chot cua Diem).
       @Query("SELECT m.id FROM InventoryMovement m "
                     + "WHERE m.merchantId = :merchantId AND m.storeId = :storeId "
                     + "AND m.occurredAt >= :startDateTime AND m.occurredAt < :endDateTime "
                     + "AND NOT EXISTS (SELECT r FROM StockDailyCloseMovementRef r "
                     + "WHERE r.movementId = m.id AND r.dailyClose.id <> :excludeCloseId) "
                     + "ORDER BY m.occurredAt, m.id")
       List<String> findDailyCloseWindowMovementIds(@Param("merchantId") String merchantId,
                     @Param("storeId") String storeId,
                     @Param("startDateTime") LocalDateTime startDateTime,
                     @Param("endDateTime") LocalDateTime endDateTime,
                     @Param("excludeCloseId") String excludeCloseId);

       // 6A-7: tong delta toan thoi gian theo product de doi soat ton tong.
       @Query("SELECT m.merchantProductId, COALESCE(SUM(m.quantityDelta), 0) FROM InventoryMovement m "
                     + "WHERE m.merchantId = :merchantId AND m.storeId = :storeId "
                     + "AND m.merchantProductId IN :productIds GROUP BY m.merchantProductId")
       List<Object[]> sumDeltaAllTimeByProductIds(@Param("merchantId") String merchantId,
                     @Param("storeId") String storeId,
                     @Param("productIds") java.util.Collection<String> productIds);
}
