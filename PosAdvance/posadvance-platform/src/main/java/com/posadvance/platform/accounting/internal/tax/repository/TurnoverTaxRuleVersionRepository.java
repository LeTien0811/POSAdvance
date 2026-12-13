package com.posadvance.platform.accounting.internal.tax.repository;

import com.posadvance.platform.accounting.api.tax.TurnoverTaxComponent;
import com.posadvance.platform.accounting.internal.tax.domain.TurnoverTaxRuleVersion;
import org.springframework.data.jpa.repository.*;
import java.time.Instant;
import java.util.List;

public interface TurnoverTaxRuleVersionRepository extends JpaRepository<TurnoverTaxRuleVersion,String> {
    @Query("select r from TurnoverTaxRuleVersion r where r.merchantId = :merchant and r.profileVersionId = :profile and r.activityCode = :activity and r.component = :component and r.approvalStatus = com.posadvance.platform.accounting.api.tax.TaxProfileApprovalStatus.APPROVED and r.effectiveFrom <= :at and (r.effectiveTo is null or r.effectiveTo >= :at)")
    List<TurnoverTaxRuleVersion> findEffectiveApproved(String merchant,String profile,String activity,TurnoverTaxComponent component,Instant at);
}
