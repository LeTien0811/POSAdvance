package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.PricingChangeAudit;

@Repository
public interface PricingChangeAuditRepository extends JpaRepository<PricingChangeAudit, String> {

    Page<PricingChangeAudit> findByMerchantIdAndProductIdAndUnitCodeOrderByCreatedAtDesc(
            String merchantId, String productId, String unitCode, Pageable pageable);
}
