package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockIssueVoucher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StockIssueVoucherRepository extends JpaRepository<StockIssueVoucher, String> {

    Optional<StockIssueVoucher> findByIdAndMerchantId(String id, String merchantId);

    Page<StockIssueVoucher> findByMerchantIdAndStoreId(String merchantId, String storeId, Pageable pageable);

    Page<StockIssueVoucher> findByMerchantId(String merchantId, Pageable pageable);

    boolean existsByMerchantIdAndStoreIdAndVoucherNo(String merchantId, String storeId, String voucherNo);
}
