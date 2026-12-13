package com.posadvance.platform.accounting.api.tax;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Resolved tax rule defining VAT classification and rate for a specific product item.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxRuleDto {

    private String ruleId;
    private String ruleVersion;
    private String productCategoryId;
    private TaxCategory taxCategory;
    private String taxRateCode;
    private BigDecimal vatRate; // e.g. 0.10 for 10%, 0.08 for 8%, 0.05 for 5%, 0 for ZERO/NON/OUT
    private Boolean isTaxInclusive;
    private String legalReference;
    private List<String> legalProvisionRefs;
    private String description;

    /**
     * Approval status under statutory review workflow.
     */
    private TaxRuleApprovalStatus approvalStatus;

    /**
     * Convenience legacy flag; returns true if approvalStatus is APPROVED or IMPLEMENTED.
     */
    private Boolean isApproved;

    private Instant effectiveFrom;
    private Instant effectiveTo;

    public boolean isLegallyApproved() {
        if (approvalStatus != null) {
            return approvalStatus == TaxRuleApprovalStatus.APPROVED || approvalStatus == TaxRuleApprovalStatus.IMPLEMENTED;
        }
        return Boolean.TRUE.equals(isApproved);
    }
}
