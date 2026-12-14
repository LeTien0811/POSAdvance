package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockTakeAdjustment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface StockTakeAdjustmentRepository extends JpaRepository<StockTakeAdjustment, String> {

    Optional<StockTakeAdjustment> findByIdAndMerchantId(String id, String merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM StockTakeAdjustment v WHERE v.id = :id AND v.merchantId = :merchantId")
    Optional<StockTakeAdjustment> findByIdAndMerchantIdWithLock(@Param("id") String id,
            @Param("merchantId") String merchantId);

    Page<StockTakeAdjustment> findByMerchantIdAndStoreId(String merchantId, String storeId, Pageable pageable);

    Page<StockTakeAdjustment> findByMerchantId(String merchantId, Pageable pageable);

    boolean existsByMerchantIdAndStoreIdAndAdjustmentNo(String merchantId, String storeId, String adjustmentNo);
}
