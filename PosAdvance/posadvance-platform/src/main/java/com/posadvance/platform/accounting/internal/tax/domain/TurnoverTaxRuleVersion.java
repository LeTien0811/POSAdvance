package com.posadvance.platform.accounting.internal.tax.domain;

import com.posadvance.platform.accounting.api.tax.*;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;
import java.math.*;
import java.time.Instant;

/** Approved FULL_GROSS rules only. Thresholds, deductions and special bases are unsupported. */
@Entity
@Table(name="turnover_tax_rule_versions",schema="accounting_schema")
@Immutable @Getter @Builder
@NoArgsConstructor(access=AccessLevel.PROTECTED)
@AllArgsConstructor(access=AccessLevel.PRIVATE)
public class TurnoverTaxRuleVersion {
    @Id @Column(name="rule_version_id",length=64) private String ruleVersionId;
    @Column(name="merchant_id",nullable=false,length=50) private String merchantId;
    @Column(name="profile_version_id",nullable=false,length=64) private String profileVersionId;
    @Column(name="activity_code",nullable=false,length=64) private String activityCode;
    @Enumerated(EnumType.STRING) @Column(name="component",nullable=false) private TurnoverTaxComponent component;
    @Column(name="applicable",nullable=false) private Boolean applicable;
    @Column(name="tax_base_policy",nullable=false,length=32) private String taxBasePolicy;
    @Column(name="rate",precision=12,scale=8) private BigDecimal rate;
    @Column(name="currency_code",nullable=false,length=3) private String currencyCode;
    @Column(name="rounding_scale",nullable=false) private Integer roundingScale;
    @Enumerated(EnumType.STRING) @Column(name="rounding_mode",nullable=false) private RoundingMode roundingMode;
    @Column(name="effective_from",nullable=false) private Instant effectiveFrom;
    @Column(name="effective_to") private Instant effectiveTo;
    @Enumerated(EnumType.STRING) @Column(name="approval_status",nullable=false) private TaxProfileApprovalStatus approvalStatus;
    @Column(name="approved_by") private String approvedBy;
    @Column(name="approved_at") private Instant approvedAt;
    @Column(name="legal_reference",nullable=false,columnDefinition="text") private String legalReference;
    @Column(name="approval_evidence",nullable=false,columnDefinition="text") private String approvalEvidence;

    @PrePersist
    public void validate() {
        if (blank(ruleVersionId) || blank(merchantId) || blank(profileVersionId) || blank(activityCode) || component == null ||
                applicable == null || blank(currencyCode) || !currencyCode.matches("[A-Z]{3}") ||
                roundingScale == null || roundingScale < 0 || roundingScale > 4 || roundingMode == null ||
                effectiveFrom == null || effectiveFrom.getNano()%1000 != 0 ||
                (effectiveTo != null && (effectiveTo.isBefore(effectiveFrom) || effectiveTo.getNano()%1000 != 0)) ||
                approvalStatus == null || blank(legalReference) || blank(approvalEvidence) ||
                (Boolean.TRUE.equals(applicable) && (!"FULL_GROSS".equals(taxBasePolicy) || rate == null || rate.signum() <= 0 ||
                        rate.compareTo(BigDecimal.ONE) > 0 || rate.scale() > 8)) ||
                (Boolean.FALSE.equals(applicable) && (!"NOT_APPLICABLE".equals(taxBasePolicy) || rate != null))) {
            throw new TaxResolutionException("TURNOVER_RULE_INVALID",merchantId,"Complete explicit turnover policy required; special bases need legal review");
        }
        if (approvalStatus == TaxProfileApprovalStatus.APPROVED && (blank(approvedBy) || approvedAt == null))
            throw new TaxResolutionException("TURNOVER_RULE_NOT_APPROVED",merchantId,"Explicit legal approval required");
    }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
