package com.posadvance.platform.accounting.internal.tax.domain;

import com.posadvance.platform.accounting.api.tax.*;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

/** Append-only evidence. Approved periods are inclusive, matching existing Tax Engine semantics. */
@Entity
@Table(name="taxpayer_profile_versions", schema="accounting_schema")
@Immutable
@Getter
@NoArgsConstructor(access=AccessLevel.PROTECTED)
@AllArgsConstructor(access=AccessLevel.PRIVATE)
@Builder
public class TaxpayerProfileVersion {
    @Id @Column(name="profile_version_id", length=64) private String profileVersionId;
    @Column(name="merchant_id", nullable=false, length=50) private String merchantId;
    @Column(name="version_number", nullable=false, length=64) private String versionNumber;
    @Column(name="taxpayer_id", nullable=false, length=64) private String taxpayerId;
    @Column(name="tax_code", length=50) private String taxCode; // nullable từ V5_160: mã số thuế không còn bắt buộc khi lưu cấu hình
    @Column(name="legal_name", nullable=false) private String legalName;
    @Enumerated(EnumType.STRING) @Column(name="taxpayer_type", nullable=false) private TaxpayerType taxpayerType;
    @Enumerated(EnumType.STRING) @Column(name="calculation_method", nullable=false) private TaxCalculationMethod calculationMethod;
    @Enumerated(EnumType.STRING) @Column(name="direct_tax_basis") private DirectTaxBasis directTaxBasis;
    @Column(name="vat_registered", nullable=false) private Boolean vatRegistered;
    @Enumerated(EnumType.STRING) @Column(name="rounding_policy", nullable=false) private RoundingPolicy roundingPolicy;
    @Enumerated(EnumType.STRING) @Column(name="vat_price_policy", nullable=false) private VatPricePolicy vatPricePolicy;
    @Column(name="effective_from", nullable=false) private Instant effectiveFrom;
    @Column(name="effective_to") private Instant effectiveTo;
    @Enumerated(EnumType.STRING) @Column(name="approval_status", nullable=false) private TaxProfileApprovalStatus approvalStatus;
    @Column(name="approved_by") private String approvedBy;
    @Column(name="approved_at") private Instant approvedAt;
    @Column(name="approval_evidence", columnDefinition="text") private String approvalEvidence;
    @Column(name="supersedes_version_id", length=64) private String supersedesVersionId;
    @Column(name="changed_by", nullable=false) private String changedBy;
    @Column(name="change_reason", nullable=false, length=1000) private String changeReason;
    @Column(name="created_at", nullable=false) private Instant createdAt;
    /** TAX-UNLOCK-1: kỳ kê khai; phiên bản cũ NULL, bản CONFIGURED bắt buộc có. */
    @Enumerated(EnumType.STRING) @Column(name="filing_period", length=16) private TaxFilingPeriod filingPeriod;

    @PrePersist
    public void validate() {
        if (blank(profileVersionId) || blank(merchantId) || blank(versionNumber) || blank(taxpayerId) ||
                (taxCode != null && taxCode.isBlank()) || blank(legalName) || blank(changedBy) ||
                blank(changeReason) || createdAt == null ||
                taxpayerType == null || calculationMethod == null || approvalStatus == null || vatRegistered == null ||
                roundingPolicy == null || vatPricePolicy == null || effectiveFrom == null ||
                (effectiveTo != null && effectiveTo.isBefore(effectiveFrom)) ||
                effectiveFrom.getNano() % 1000 != 0 || (effectiveTo != null && effectiveTo.getNano() % 1000 != 0)) {
            throw new TaxResolutionException("TAX_PROFILE_INVALID", merchantId, "Complete valid taxpayer version required");
        }
        if ((calculationMethod == TaxCalculationMethod.CREDIT_METHOD &&
                (taxpayerType != TaxpayerType.ENTERPRISE || directTaxBasis != null || !Boolean.TRUE.equals(vatRegistered))) ||
                (calculationMethod == TaxCalculationMethod.DIRECT_METHOD && directTaxBasis == null) ||
                (taxpayerType == TaxpayerType.HOUSEHOLD_BUSINESS &&
                        (calculationMethod != TaxCalculationMethod.DIRECT_METHOD || directTaxBasis != DirectTaxBasis.TURNOVER))) {
            throw new TaxResolutionException("TAX_PROFILE_INVALID", merchantId, "Taxpayer method/classification conflict");
        }
        if (approvalStatus == TaxProfileApprovalStatus.CONFIGURED && filingPeriod == null) {
            throw new TaxResolutionException("TAX_PROFILE_INVALID", merchantId, "Configured version requires a filing period");
        }
        if (approvalStatus == TaxProfileApprovalStatus.APPROVED &&
                (approvedAt == null || blank(approvedBy) || blank(approvalEvidence))) {
            throw new TaxResolutionException("TAX_PROFILE_NOT_APPROVED", merchantId, "Legal approval evidence required");
        }
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    public TaxpayerProfile toProfile() {
        validate();
        if (approvalStatus != TaxProfileApprovalStatus.APPROVED || approvedAt == null ||
                approvedBy == null || approvedBy.isBlank() || approvalEvidence == null || approvalEvidence.isBlank()) {
            throw new TaxResolutionException("TAX_PROFILE_NOT_APPROVED", merchantId, "Approved taxpayer evidence is required");
        }
        return mappedProfile(effectiveFrom,effectiveTo);
    }

    /** Approval is established by the decision-backed projection, never by updating this revision. */
    public TaxpayerProfile toEffectiveProfile(Instant from,Instant to) {
        validate();
        if (from==null || from.isBefore(effectiveFrom) || (to!=null && !from.isBefore(to)) ||
                (effectiveTo!=null && (to==null || to.isAfter(effectiveTo))))
            throw new TaxResolutionException("TAX_PROFILE_INVALID",merchantId,"Timeline exceeds immutable revision validity");
        return mappedProfile(from,to);
    }

    private TaxpayerProfile mappedProfile(Instant from,Instant to) {
        return TaxpayerProfile.builder().merchantId(merchantId).taxpayerId(taxpayerId)
                .taxIdentificationNumber(taxCode).legalName(legalName).calculationMethod(calculationMethod)
                .taxpayerType(taxpayerType).directTaxBasis(directTaxBasis).defaultVatPricePolicy(vatPricePolicy)
                .vatRegistered(vatRegistered).defaultRoundingPolicy(roundingPolicy)
                .activeProfileVersion(profileVersionId).filingPeriod(filingPeriod).effectiveFrom(from).effectiveTo(to)
                .status("ACTIVE").build();
    }

    public TaxProfileVersionResponse response() {
        return new TaxProfileVersionResponse(profileVersionId,merchantId,taxpayerId,taxCode,legalName,
                taxpayerType,calculationMethod,directTaxBasis,vatRegistered,roundingPolicy,vatPricePolicy,
                effectiveFrom,effectiveTo,approvalStatus,supersedesVersionId,createdAt,filingPeriod);
    }
}
