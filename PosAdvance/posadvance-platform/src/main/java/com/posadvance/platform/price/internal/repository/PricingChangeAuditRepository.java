package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.PricingChangeAudit;

@Repository
public interface PricingChangeAuditRepository extends JpaRepository<PricingChangeAudit, String> {

    Page<PricingChangeAudit> findByMerchantIdAndProductIdAndUnitCodeOrderByCreatedAtDesc(
            String merchantId, String productId, String unitCode, Pageable pageable);

    /** Lịch sử audit một cặp, lọc Điểm tùy chọn (Commit 2b). */
    @Query("SELECT a FROM PricingChangeAudit a WHERE a.merchantId = :merchantId "
            + "AND a.productId = :productId AND a.unitCode = :unitCode "
            + "AND (:storeId IS NULL OR a.storeId = :storeId) "
            + "ORDER BY a.createdAt DESC")
    Page<PricingChangeAudit> findPairHistory(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("productId") String productId,
            @Param("unitCode") String unitCode,
            Pageable pageable);
}
