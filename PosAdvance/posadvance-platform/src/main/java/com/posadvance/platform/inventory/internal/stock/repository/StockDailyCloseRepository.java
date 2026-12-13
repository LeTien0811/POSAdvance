package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockDailyClose;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface StockDailyCloseRepository extends JpaRepository<StockDailyClose, String> {

    Optional<StockDailyClose> findByIdAndMerchantId(String id, String merchantId);

    Optional<StockDailyClose> findByStoreIdAndBusinessDate(String storeId, LocalDate businessDate);

    boolean existsByStoreIdAndBusinessDate(String storeId, LocalDate businessDate);

    Page<StockDailyClose> findByMerchantIdAndStoreId(String merchantId, String storeId, Pageable pageable);

    Page<StockDailyClose> findByMerchantId(String merchantId, Pageable pageable);
}
