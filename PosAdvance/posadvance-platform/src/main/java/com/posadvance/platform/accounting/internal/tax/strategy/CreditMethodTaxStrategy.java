package com.posadvance.platform.accounting.internal.tax.strategy;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;

/**
 * Credit Method (Phương pháp khấu trừ thuế) implementation under Law 48/2024/QH15.
 * Line VAT formulas:
 * - Inclusive: Base = round(Amount / (1 + Rate)), VAT = Amount - Base, Payable = Amount.
 * - Exclusive: Base = Amount, VAT = round(Base * Rate), Payable = Base + VAT.
 * - ZERO_RATE: Base = Amount, VAT = 0, Payable = Amount.
 * - NON_TAXABLE: Base = 0, VAT = 0, NonTaxable = Amount, Payable = Amount.
 * - OUT_OF_SCOPE: Base = 0, VAT = 0, OutsideScope = Amount, Payable = Amount.
 */
@Slf4j
@Component
public class CreditMethodTaxStrategy implements TaxCalculationStrategy {

    private static final int SCALE = 0; // Standard integer scale for VND currency
    private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;

    @Override
    public TaxCalculationMethod getMethod() {
        return TaxCalculationMethod.CREDIT_METHOD;
    }

    @Override
    public TaxQuoteResult calculate(TaxQuoteRequest request, TaxpayerProfile profile, TaxResolver resolver) {
        Instant now = Instant.now();
        Instant taxPoint = request.getTaxPointAt() != null
                ? request.getTaxPointAt()
                : (request.getQuoteTimestamp() != null ? request.getQuoteTimestamp() : now);

        // Persistent profiles cannot be quoted under an overridden or unimplemented rounding policy.
        if (profile.getTaxpayerType() != null) {
            if (request.getRoundingPolicy() != null && request.getRoundingPolicy() != profile.getDefaultRoundingPolicy()) {
                throw new TaxResolutionException("TAX_ROUNDING_POLICY_MISMATCH", request.getMerchantId(),
                        "Quote rounding must match the Merchant taxpayer profile");
            }
            if (profile.getDefaultRoundingPolicy() != RoundingPolicy.PER_LINE) {
                throw new TaxResolutionException("TAX_ROUNDING_UNSUPPORTED", request.getMerchantId(),
                        "Credit strategy currently implements per-line rounding only");
            }
        }

        RoundingPolicy roundingPolicy = request.getRoundingPolicy() != null
                ? request.getRoundingPolicy()
                : (profile.getDefaultRoundingPolicy() != null ? profile.getDefaultRoundingPolicy() : RoundingPolicy.PER_LINE);

        if (request.getLines() == null || request.getLines().isEmpty()) {
            return TaxQuoteResult.builder()
                    .quoteId(UUID.randomUUID().toString())
                    .merchantId(request.getMerchantId())
                    .storeId(request.getStoreId())
                    .taxpayerProfileVersion(profile.getActiveProfileVersion())
                    .policyVersion(request.getPolicyVersion())
                    .calculationMethod(TaxCalculationMethod.CREDIT_METHOD)
                    .calculationStatus(TaxCalculationStatus.CALCULATED)
                    .roundingPolicy(roundingPolicy)
                    .totalTaxableBase(BigDecimal.ZERO)
                    .totalVatAmount(BigDecimal.ZERO)
                    .totalNonTaxableAmount(BigDecimal.ZERO)
                    .totalOutsideScopeAmount(BigDecimal.ZERO)
                    .totalPayableAmount(BigDecimal.ZERO)
                    .roundingDifference(BigDecimal.ZERO)
                    .lines(Collections.emptyList())
                    .taxBreakdowns(Collections.emptyList())
                    .quoteAt(request.getQuoteTimestamp() != null ? request.getQuoteTimestamp() : now)
                    .taxPointAt(taxPoint)
                    .evaluatedAt(now)
                    .roundingEvidence("No lines present; empty quote totals zeroed.")
                    .build();
        }

        List<TaxQuoteLineResult> lineResults = new ArrayList<>();
        BigDecimal totalTaxableBase = BigDecimal.ZERO;
        BigDecimal totalVatAmount = BigDecimal.ZERO;
        BigDecimal totalNonTaxableAmount = BigDecimal.ZERO;
        BigDecimal totalOutsideScopeAmount = BigDecimal.ZERO;
        BigDecimal totalPayable = BigDecimal.ZERO;

        for (TaxQuoteLineRequest lineReq : request.getLines()) {
            if (lineReq == null || lineReq.getLineAmount() == null || lineReq.getLineAmount().signum() < 0) {
                throw new TaxResolutionException("TAX_LINE_AMOUNT_INVALID", request.getMerchantId(),
                        "A non-negative authoritative line amount is required");
            }
            BigDecimal lineAmount = lineReq.getLineAmount().setScale(SCALE, ROUNDING_MODE);

            // Phân loại VAT động của Product (6A-3) là nguồn phân loại
            // đã xác minh ở module sở hữu; Tax Core vẫn quyết định
            // phương pháp/chính sách giá theo hồ sơ Chuỗi và tính tiền.
            // Không có phân loại động thì giữ đường rule theo product.
            boolean dynamicVat = lineReq.getVatClassificationCode() != null
                    && !lineReq.getVatClassificationCode().isBlank();
            TaxRuleDto rule = dynamicVat ? null : resolver.resolveRule(
                    request.getMerchantId(),
                    lineReq.getMerchantProductId(),
                    taxPoint,
                    request.getPolicyVersion()
            );

            TaxCategory category;
            BigDecimal vatRate;
            String taxRateCode;
            String ruleId;
            String ruleVersion;
            String legalReference;
            List<String> legalProvisionRefs;
            Instant ruleEffectiveFrom;
            Instant ruleEffectiveTo;
            Boolean ruleInclusive;
            if (dynamicVat) {
                String treatment = lineReq.getVatTaxTreatment() == null ? ""
                        : lineReq.getVatTaxTreatment().trim().toUpperCase(Locale.ROOT);
                BigDecimal ratePercent = lineReq.getVatRatePercent();
                BigDecimal rateFraction = lineReq.getVatRateFraction();
                switch (treatment) {
                    case "TAXABLE" -> {
                        if (ratePercent == null || rateFraction == null
                                || ratePercent.signum() < 0
                                || ratePercent.compareTo(new BigDecimal("100")) > 0
                                || rateFraction.compareTo(ratePercent.movePointLeft(2)) != 0) {
                            throw new TaxResolutionException("TAX_CLASSIFICATION_INVALID",
                                    request.getMerchantId(),
                                    "TAXABLE classification needs a consistent ratePercent/rateFraction");
                        }
                        category = ratePercent.signum() == 0
                                ? TaxCategory.ZERO_RATE : TaxCategory.TAXABLE_RATE;
                        vatRate = rateFraction;
                    }
                    case "EXEMPT" -> {
                        if (ratePercent != null || rateFraction != null) {
                            throw new TaxResolutionException("TAX_CLASSIFICATION_INVALID",
                                    request.getMerchantId(),
                                    "EXEMPT classification must not carry a rate");
                        }
                        category = TaxCategory.NON_TAXABLE;
                        vatRate = BigDecimal.ZERO;
                    }
                    case "NOT_DECLARED" -> {
                        if (ratePercent != null || rateFraction != null) {
                            throw new TaxResolutionException("TAX_CLASSIFICATION_INVALID",
                                    request.getMerchantId(),
                                    "NOT_DECLARED classification must not carry a rate");
                        }
                        category = TaxCategory.OUT_OF_SCOPE;
                        vatRate = BigDecimal.ZERO;
                    }
                    default -> throw new TaxResolutionException("TAX_CLASSIFICATION_INVALID",
                            request.getMerchantId(),
                            "Unknown VAT tax treatment: " + treatment);
                }
                if (lineReq.getTaxCategory() != null
                        && lineReq.getTaxCategory() != category) {
                    throw new TaxResolutionException("TAX_CLASSIFICATION_MISMATCH",
                            request.getMerchantId(),
                            "Line taxCategory conflicts with the Product VAT classification");
                }
                taxRateCode = lineReq.getVatEinvoiceTaxCode() != null
                        && !lineReq.getVatEinvoiceTaxCode().isBlank()
                        ? lineReq.getVatEinvoiceTaxCode().trim()
                        : lineReq.getVatClassificationCode().trim();
                ruleId = lineReq.getVatClassificationCode().trim();
                ruleVersion = null;
                legalReference = null;
                legalProvisionRefs = List.of();
                ruleEffectiveFrom = null;
                ruleEffectiveTo = null;
                ruleInclusive = null;
            } else {
                category = rule.getTaxCategory();
                if (category == null || (category == TaxCategory.TAXABLE_RATE &&
                        (rule.getVatRate() == null || rule.getVatRate().signum() <= 0 ||
                                rule.getVatRate().compareTo(BigDecimal.ONE) > 0))) {
                    throw new TaxResolutionException("TAX_RULE_INVALID", request.getMerchantId(),
                            "Tax category and a positive fractional taxable rate are required; zero rate needs explicit classification");
                }
                vatRate = rule.getVatRate() != null ? rule.getVatRate() : BigDecimal.ZERO;
                taxRateCode = rule.getTaxRateCode();
                ruleId = rule.getRuleId();
                ruleVersion = rule.getRuleVersion();
                legalReference = rule.getLegalReference();
                legalProvisionRefs = rule.getLegalProvisionRefs();
                ruleEffectiveFrom = rule.getEffectiveFrom();
                ruleEffectiveTo = rule.getEffectiveTo();
                ruleInclusive = rule.getIsTaxInclusive();
            }

            Boolean merchantInclusive = profile.getDefaultVatPricePolicy() == null ? null
                    : profile.getDefaultVatPricePolicy() == VatPricePolicy.INCLUSIVE;
            if (merchantInclusive != null && lineReq.getIsTaxInclusive() != null &&
                    !merchantInclusive.equals(lineReq.getIsTaxInclusive())) {
                throw new TaxResolutionException("TAX_PRICE_POLICY_MISMATCH", request.getMerchantId(),
                        "Line pricing conflicts with the inherited Merchant pricing policy");
            }
            boolean isInclusive = merchantInclusive != null ? merchantInclusive : (lineReq.getIsTaxInclusive() != null
                    ? lineReq.getIsTaxInclusive()
                    : (ruleInclusive != null ? ruleInclusive : true));

            BigDecimal taxableBase;
            BigDecimal vatAmount;
            BigDecimal nonTaxableAmount = BigDecimal.ZERO;
            BigDecimal outsideScopeAmount = BigDecimal.ZERO;
            BigDecimal linePayable;
            String roundingDetail;

            switch (category) {
                case TAXABLE_RATE -> {
                    if (isInclusive) {
                        // Formula: Base = round(Gross / (1 + Rate)), VAT = Gross - Base
                        BigDecimal denominator = BigDecimal.ONE.add(vatRate);
                        taxableBase = lineAmount.divide(denominator, SCALE, ROUNDING_MODE);
                        vatAmount = lineAmount.subtract(taxableBase);
                        linePayable = lineAmount;
                        roundingDetail = "Inclusive: Base=round(" + lineAmount + "/(1+" + vatRate + "))=" + taxableBase +
                                ", VAT=" + lineAmount + "-" + taxableBase + "=" + vatAmount;
                    } else {
                        // Formula: Base = Net, VAT = round(Base * Rate), Payable = Base + VAT
                        taxableBase = lineAmount;
                        vatAmount = taxableBase.multiply(vatRate).setScale(SCALE, ROUNDING_MODE);
                        linePayable = taxableBase.add(vatAmount);
                        roundingDetail = "Exclusive: Base=" + taxableBase + ", VAT=round(" + taxableBase + "*" + vatRate + ")=" + vatAmount;
                    }
                    totalTaxableBase = totalTaxableBase.add(taxableBase);
                    totalVatAmount = totalVatAmount.add(vatAmount);
                }
                case ZERO_RATE -> {
                    taxableBase = lineAmount;
                    vatAmount = BigDecimal.ZERO;
                    linePayable = lineAmount;
                    totalTaxableBase = totalTaxableBase.add(taxableBase);
                    totalVatAmount = totalVatAmount.add(vatAmount);
                    roundingDetail = "Zero-rate: Base=" + taxableBase + ", VAT=0";
                }
                case NON_TAXABLE -> {
                    taxableBase = BigDecimal.ZERO;
                    vatAmount = BigDecimal.ZERO;
                    nonTaxableAmount = lineAmount;
                    linePayable = lineAmount;
                    totalNonTaxableAmount = totalNonTaxableAmount.add(nonTaxableAmount);
                    roundingDetail = "Non-taxable (Article 5): NonTaxable=" + lineAmount;
                }
                case OUT_OF_SCOPE -> {
                    taxableBase = BigDecimal.ZERO;
                    vatAmount = BigDecimal.ZERO;
                    outsideScopeAmount = lineAmount;
                    linePayable = lineAmount;
                    totalOutsideScopeAmount = totalOutsideScopeAmount.add(outsideScopeAmount);
                    roundingDetail = "Out-of-scope: OutsideScope=" + lineAmount;
                }
                default -> throw new IllegalStateException("Unexpected tax category: " + category);
            }

            totalPayable = totalPayable.add(linePayable);

            TaxQuoteLineResult lineResult = TaxQuoteLineResult.builder()
                    .lineId(lineReq.getLineId())
                    .merchantProductId(lineReq.getMerchantProductId())
                    .lineAmount(lineAmount)
                    .taxCategory(category)
                    .taxRateCode(taxRateCode)
                    .vatRate(vatRate)
                    .taxableBase(taxableBase)
                    .vatAmount(vatAmount)
                    .nonTaxableAmount(nonTaxableAmount)
                    .outsideScopeAmount(outsideScopeAmount)
                    .isTaxInclusive(isInclusive)
                    .linePayable(linePayable)
                    .ruleId(ruleId)
                    .ruleVersion(ruleVersion)
                    .legalReference(legalReference)
                    .legalProvisionRefs(legalProvisionRefs)
                    .effectiveFrom(ruleEffectiveFrom)
                    .effectiveTo(ruleEffectiveTo)
                    .quoteAt(request.getQuoteTimestamp() != null ? request.getQuoteTimestamp() : now)
                    .taxPointAt(taxPoint)
                    .roundingEvidence(roundingDetail)
                    .build();

            lineResults.add(lineResult);
        }

        // Aggregate Rate Breakdowns
        Map<String, TaxRateBreakdownDto> breakdownMap = new LinkedHashMap<>();
        for (TaxQuoteLineResult lr : lineResults) {
            String key = lr.getTaxCategory() + "_" + (lr.getTaxRateCode() != null ? lr.getTaxRateCode() : "NONE");
            TaxRateBreakdownDto b = breakdownMap.computeIfAbsent(key, k -> TaxRateBreakdownDto.builder()
                    .taxCategory(lr.getTaxCategory())
                    .taxRateCode(lr.getTaxRateCode())
                    .vatRate(lr.getVatRate())
                    .taxableBase(BigDecimal.ZERO)
                    .vatAmount(BigDecimal.ZERO)
                    .nonTaxableAmount(BigDecimal.ZERO)
                    .outsideScopeAmount(BigDecimal.ZERO)
                    .grossPayable(BigDecimal.ZERO)
                    .itemCount(0)
                    .ruleId(lr.getRuleId())
                    .ruleVersion(lr.getRuleVersion())
                    .legalReference(lr.getLegalReference())
                    .legalProvisionRefs(lr.getLegalProvisionRefs())
                    .build());

            b.setTaxableBase(b.getTaxableBase().add(lr.getTaxableBase()));
            b.setVatAmount(b.getVatAmount().add(lr.getVatAmount()));
            b.setNonTaxableAmount(b.getNonTaxableAmount().add(lr.getNonTaxableAmount()));
            b.setOutsideScopeAmount(b.getOutsideScopeAmount().add(lr.getOutsideScopeAmount()));
            b.setGrossPayable(b.getGrossPayable().add(lr.getLinePayable()));
            b.setItemCount(b.getItemCount() + 1);
        }

        // Totals Invariant Verification:
        BigDecimal sumOfParts = totalTaxableBase
                .add(totalVatAmount)
                .add(totalNonTaxableAmount)
                .add(totalOutsideScopeAmount);

        BigDecimal diff = totalPayable.subtract(sumOfParts);

        return TaxQuoteResult.builder()
                .quoteId(UUID.randomUUID().toString())
                .merchantId(request.getMerchantId())
                .storeId(request.getStoreId())
                .taxpayerProfileVersion(profile.getActiveProfileVersion())
                .policyVersion(request.getPolicyVersion())
                .calculationMethod(TaxCalculationMethod.CREDIT_METHOD)
                .calculationStatus(TaxCalculationStatus.CALCULATED)
                .roundingPolicy(roundingPolicy)
                .totalTaxableBase(totalTaxableBase)
                .totalVatAmount(totalVatAmount)
                .totalNonTaxableAmount(totalNonTaxableAmount)
                .totalOutsideScopeAmount(totalOutsideScopeAmount)
                .totalPayableAmount(totalPayable)
                .roundingDifference(diff)
                .lines(lineResults)
                .taxBreakdowns(new ArrayList<>(breakdownMap.values()))
                .quoteAt(request.getQuoteTimestamp() != null ? request.getQuoteTimestamp() : now)
                .taxPointAt(taxPoint)
                .evaluatedAt(now)
                .roundingEvidence("Line-by-line evaluated. Sum of components=" + sumOfParts + ", totalPayable=" + totalPayable + ", roundingDifference=" + diff)
                .build();
    }
}

