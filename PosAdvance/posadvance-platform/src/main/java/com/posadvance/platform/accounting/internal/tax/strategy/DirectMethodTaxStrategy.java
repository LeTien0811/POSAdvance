package com.posadvance.platform.accounting.internal.tax.strategy;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfile;
import com.posadvance.platform.accounting.internal.tax.repository.TurnoverTaxRuleVersionRepository;
import com.posadvance.platform.product.api.ProductTurnoverActivityApi;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Pilot: explicit turnover-VAT evidence only. Never quote credit VAT or PIT here. */
@Component
@RequiredArgsConstructor
public class DirectMethodTaxStrategy implements TaxCalculationStrategy {

    private final ProductTurnoverActivityApi products;
    private final TurnoverTaxRuleVersionRepository rules;

    @Override
    public TaxCalculationMethod getMethod() {
        return TaxCalculationMethod.DIRECT_METHOD;
    }

    @Override
    public TaxQuoteResult calculate(TaxQuoteRequest request, TaxpayerProfile profile, TaxResolver resolver) {
        if (!request.isDirectTurnoverPos()) throw invalid(request, "TAX_METHOD_UNSUPPORTED");
        if (profile.getDirectTaxBasis() != DirectTaxBasis.TURNOVER) throw invalid(request, "TAX_DIRECT_BASIS_UNSUPPORTED");
        if (!"VND".equals(request.getCurrencyCode()) || request.getTaxPointAt()==null
                || request.getStoreId()==null || profile.getActiveProfileVersion()==null
                || profile.getDefaultRoundingPolicy()!=RoundingPolicy.PER_LINE
                || request.getLines()==null || request.getLines().isEmpty())
            throw invalid(request, "TURNOVER_POS_EVIDENCE_INVALID");
        var merchant=request.getMerchantId();
        var at=request.getTaxPointAt();
        var profileId=profile.getActiveProfileVersion();
        var productIds=request.getLines().stream().map(TaxQuoteLineRequest::getMerchantProductId).distinct().toList();
        var bindings=products.findActivities(merchant,productIds);
        if (productIds.stream().anyMatch(id -> !"DISTRIBUTION_GOODS".equals(bindings.get(id))))
            throw invalid(request,"TURNOVER_ACTIVITY_MAPPING_REQUIRED");
        var found=rules.findEffectiveApproved(merchant,profileId,"DISTRIBUTION_GOODS",TurnoverTaxComponent.VAT,at);
        if (found.size()!=1) throw invalid(request,"TURNOVER_VAT_RULE_REQUIRED");
        var rule=found.getFirst();
        rule.validate();
        if (!"VND".equals(rule.getCurrencyCode())
                || !merchant.equals(rule.getMerchantId()) || !profileId.equals(rule.getProfileVersionId())
                || !"DISTRIBUTION_GOODS".equals(rule.getActivityCode()) || rule.getComponent()!=TurnoverTaxComponent.VAT
                || rule.getApprovalStatus()!=TaxProfileApprovalStatus.APPROVED
                || at.isBefore(rule.getEffectiveFrom()) || (rule.getEffectiveTo()!=null && at.isAfter(rule.getEffectiveTo()))
                || rule.getApprovedAt().isAfter(at))
            throw invalid(request,"TURNOVER_VAT_RULE_REQUIRED");
        var items=new ArrayList<TaxQuoteLineResult>();
        BigDecimal gross=BigDecimal.ZERO;
        for (var line : request.getLines()) {
            var base=line.getLineAmount();
            if (base==null || base.signum()<0 || base.scale()>4) throw invalid(request,"TURNOVER_POS_EVIDENCE_INVALID");
            boolean applicable=Boolean.TRUE.equals(rule.getApplicable());
            BigDecimal seller=applicable ? base.multiply(rule.getRate()).setScale(rule.getRoundingScale(),rule.getRoundingMode()) : BigDecimal.ZERO;
            var evidence=new DirectTurnoverEvidence(rule.getActivityCode(),rule.getRuleVersionId(),profileId,rule.getRate(),base,seller,
                    rule.getLegalReference(),rule.getEffectiveFrom(),rule.getEffectiveTo(),rule.getRoundingScale(),rule.getRoundingMode().name());
            items.add(TaxQuoteLineResult.builder().lineId(line.getLineId()).merchantProductId(line.getMerchantProductId())
                    .lineAmount(base).linePayable(base).taxableBase(BigDecimal.ZERO).vatAmount(BigDecimal.ZERO)
                    .directTurnover(evidence).taxPointAt(at).build());
            gross=gross.add(base);
        }
        return TaxQuoteResult.builder().quoteId(UUID.randomUUID().toString()).merchantId(merchant)
                .storeId(request.getStoreId()).taxpayerProfileVersion(profileId).calculationMethod(getMethod())
                .calculationStatus(TaxCalculationStatus.CALCULATED).roundingPolicy(profile.getDefaultRoundingPolicy())
                .totalPayableAmount(gross).totalTaxableBase(BigDecimal.ZERO).totalVatAmount(BigDecimal.ZERO)
                .taxPointAt(at).quoteAt(request.getQuoteTimestamp()).evaluatedAt(Instant.now()).lines(items).build();
    }

    private TaxResolutionException invalid(TaxQuoteRequest request,String code) {
        return new TaxResolutionException(code,request.getMerchantId(),"VAT theo doanh thu yêu cầu hồ sơ và quy tắc đã duyệt, còn hiệu lực.");
    }
}
