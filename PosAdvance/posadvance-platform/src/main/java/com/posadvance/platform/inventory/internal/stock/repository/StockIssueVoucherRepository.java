package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockIssueVoucher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface StockIssueVoucherRepository extends JpaRepository<StockIssueVoucher, String> {

    Optional<StockIssueVoucher> findByIdAndMerchantId(String id, String merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM StockIssueVoucher v WHERE v.id = :id AND v.merchantId = :merchantId")
    Optional<StockIssueVoucher> findByIdAndMerchantIdWithLock(@Param("id") String id,
            @Param("merchantId") String merchantId);

    Page<StockIssueVoucher> findByMerchantIdAndStoreId(String merchantId, String storeId, Pageable pageable);

    Page<StockIssueVoucher> findByMerchantId(String merchantId, Pageable pageable);

    boolean existsByMerchantIdAndStoreIdAndVoucherNo(String merchantId, String storeId, String voucherNo);
}
