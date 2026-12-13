package com.posadvance.platform.accounting.internal.tax.domain;

import com.posadvance.platform.accounting.api.tax.TaxCategory;
import com.posadvance.platform.accounting.api.tax.TaxRuleApprovalStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Domain entity representing a versioned, legally traceable VAT rule.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxRule {

    private String ruleId;
    private String ruleVersion;
    private String policyVersionCode; // e.g. "VN-VAT-2026.1"
    private String merchantId;        // Null for system-wide standard statutory rules; non-null for tenant-specific overrides
    private String productClassificationCode;
    private String targetProductId;   // Optional specific product override
    private TaxCategory taxCategory;
    private String taxRateCode;       // "VAT_10", "VAT_08", "VAT_05", "VAT_00", "NON_TAXABLE", "OUT_OF_SCOPE"
    private BigDecimal vatRate;
    private Boolean isTaxInclusive;
    private TaxRuleApprovalStatus approvalStatus;
    private TaxRuleSource source;
    private String legalProvisionRef;
    private List<String> legalProvisionRefs;
    private Instant effectiveFrom;
    private Instant effectiveTo;
    private String approvedBy;
    private Instant approvedAt;
    private Boolean synthetic;        // True if generated for test fixtures (strictly blocked from production)

    public boolean isApproved() {
        return approvalStatus == TaxRuleApprovalStatus.APPROVED || approvalStatus == TaxRuleApprovalStatus.IMPLEMENTED;
    }

    public boolean isEffectiveAt(Instant timestamp) {
        if (timestamp == null) {
            return false;
        }
        boolean afterStart = effectiveFrom == null || !timestamp.isBefore(effectiveFrom);
        boolean beforeEnd = effectiveTo == null || !timestamp.isAfter(effectiveTo);
        return afterStart && beforeEnd;
    }
}

