package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockLot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface StockLotRepository extends JpaRepository<StockLot, String> {

    Optional<StockLot> findByStoreIdAndMerchantProductIdAndLotCode(String storeId, String merchantProductId, String lotCode);

    List<StockLot> findByStoreIdAndMerchantProductIdAndStatusOrderByExpiryAtAscReceivedAtAsc(
            String storeId, String merchantProductId, String status);

    List<StockLot> findByStoreIdAndMerchantProductIdAndStatusOrderByReceivedAtAsc(
            String storeId, String merchantProductId, String status);

    @Query("""
        SELECT l FROM StockLot l
        WHERE l.storeId = :storeId
          AND l.merchantProductId = :merchantProductId
          AND l.status = 'ACTIVE'
          AND (l.expiryAt IS NULL OR l.expiryAt > :now)
        ORDER BY l.expiryAt ASC NULLS LAST, l.receivedAt ASC
    """)
    List<StockLot> findAvailableLotsForFefo(
            @Param("storeId") String storeId,
            @Param("merchantProductId") String merchantProductId,
            @Param("now") LocalDateTime now
    );

    @Query("""
        SELECT l FROM StockLot l
        WHERE l.storeId = :storeId
          AND l.merchantProductId = :merchantProductId
          AND l.status = 'ACTIVE'
          AND (l.expiryAt IS NULL OR l.expiryAt > :now)
        ORDER BY l.receivedAt ASC
    """)
    List<StockLot> findAvailableLotsForFifo(
            @Param("storeId") String storeId,
            @Param("merchantProductId") String merchantProductId,
            @Param("now") LocalDateTime now
    );

    List<StockLot> findByStoreIdAndMerchantProductId(String storeId, String merchantProductId);

    @Query("""
        SELECT COALESCE(SUM(l.initialQty), 0) FROM StockLot l
        WHERE l.receiptId = :receiptId AND l.merchantProductId = :merchantProductId
    """)
    java.math.BigDecimal sumInitialQtyByReceiptIdAndMerchantProductId(
            @Param("receiptId") String receiptId,
            @Param("merchantProductId") String merchantProductId
    );

    @Query("""
        SELECT l FROM StockLot l
        WHERE l.storeId = :storeId
          AND l.status = 'ACTIVE'
          AND l.expiryAt IS NOT NULL
          AND l.expiryAt <= :threshold
        ORDER BY l.expiryAt ASC
    """)
    List<StockLot> findExpiringLots(
            @Param("storeId") String storeId,
            @Param("threshold") LocalDateTime threshold
    );
}
