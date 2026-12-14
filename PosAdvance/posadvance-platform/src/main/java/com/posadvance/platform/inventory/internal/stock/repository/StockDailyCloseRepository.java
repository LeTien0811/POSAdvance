package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockDailyClose;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.time.LocalDate;
import java.util.Optional;

public interface StockDailyCloseRepository extends JpaRepository<StockDailyClose, String> {

    Optional<StockDailyClose> findByIdAndMerchantId(String id, String merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM StockDailyClose v WHERE v.id = :id AND v.merchantId = :merchantId")
    Optional<StockDailyClose> findByIdAndMerchantIdWithLock(@Param("id") String id,
            @Param("merchantId") String merchantId);

    Optional<StockDailyClose> findByStoreIdAndBusinessDate(String storeId, LocalDate businessDate);

    boolean existsByStoreIdAndBusinessDate(String storeId, LocalDate businessDate);

    Page<StockDailyClose> findByMerchantIdAndStoreId(String merchantId, String storeId, Pageable pageable);

    Page<StockDailyClose> findByMerchantId(String merchantId, Pageable pageable);
}
