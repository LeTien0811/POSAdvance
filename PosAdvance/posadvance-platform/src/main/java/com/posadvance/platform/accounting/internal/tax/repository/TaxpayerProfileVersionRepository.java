package com.posadvance.platform.accounting.internal.tax.repository;

import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfileVersion;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;
import java.time.Instant;
import java.util.*;

public interface TaxpayerProfileVersionRepository extends JpaRepository<TaxpayerProfileVersion,String> {
    @Query("select p from TaxpayerProfileVersion p where p.merchantId = :merchant and p.approvalStatus = com.posadvance.platform.accounting.api.tax.TaxProfileApprovalStatus.APPROVED and p.effectiveFrom <= :at and (p.effectiveTo is null or p.effectiveTo >= :at)")
    List<TaxpayerProfileVersion> findEffectiveApproved(String merchant, Instant at);
    Optional<TaxpayerProfileVersion> findByProfileVersionIdAndMerchantId(String versionId,String merchantId);
    Page<TaxpayerProfileVersion> findByMerchantId(String merchantId, Pageable page);
}
