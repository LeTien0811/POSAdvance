package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockTakeAdjustment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StockTakeAdjustmentRepository extends JpaRepository<StockTakeAdjustment, String> {

    Optional<StockTakeAdjustment> findByIdAndMerchantId(String id, String merchantId);

    Page<StockTakeAdjustment> findByMerchantIdAndStoreId(String merchantId, String storeId, Pageable pageable);

    Page<StockTakeAdjustment> findByMerchantId(String merchantId, Pageable pageable);

    boolean existsByMerchantIdAndStoreIdAndAdjustmentNo(String merchantId, String storeId, String adjustmentNo);
}
