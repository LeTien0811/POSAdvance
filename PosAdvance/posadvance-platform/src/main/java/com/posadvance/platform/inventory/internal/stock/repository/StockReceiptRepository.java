package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockReceipt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StockReceiptRepository extends JpaRepository<StockReceipt, String> {

    Optional<StockReceipt> findByIdAndMerchantId(String id, String merchantId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT r FROM StockReceipt r WHERE r.id = :id AND r.merchantId = :merchantId")
    Optional<StockReceipt> findByIdAndMerchantIdWithLock(@org.springframework.data.repository.query.Param("id") String id, @org.springframework.data.repository.query.Param("merchantId") String merchantId);

    Page<StockReceipt> findByMerchantIdAndStoreId(String merchantId, String storeId, Pageable pageable);

    Page<StockReceipt> findByMerchantId(String merchantId, Pageable pageable);

    boolean existsByMerchantIdAndStoreIdAndReceiptNo(String merchantId, String storeId, String receiptNo);

    Optional<StockReceipt> findByMerchantIdAndStoreIdAndReceiptNo(String merchantId, String storeId, String receiptNo);
}
