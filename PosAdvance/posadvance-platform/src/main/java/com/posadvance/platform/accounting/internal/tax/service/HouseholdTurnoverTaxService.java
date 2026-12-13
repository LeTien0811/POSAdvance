package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.domain.TurnoverTaxRuleVersion;
import com.posadvance.platform.accounting.internal.tax.repository.TurnoverTaxRuleVersionRepository;
import com.posadvance.platform.accounting.internal.tax.resolver.TaxResolverImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class HouseholdTurnoverTaxService implements HouseholdTurnoverTaxApi {
    private final TaxProfileAccess access;
    private final TaxResolverImpl resolver;
    private final TurnoverTaxRuleVersionRepository rules;

    @Override @Transactional(readOnly=true)
    public HouseholdTurnoverTaxResult calculate(HouseholdTurnoverTaxRequest request) {
        var actor = access.require(TaxPermissions.TAX_REPORT);
        if (request == null || request.taxPointAt() == null || request.currencyCode() == null ||
                !request.currencyCode().matches("[A-Z]{3}") || request.activities() == null ||
                request.activities().isEmpty() || request.activities().size()>1000) throw invalid();
        access.requireStore(actor,request.storeId());
        var profile = resolver.getProfile(actor.merchantId(),request.taxPointAt());
        if (profile == null) throw new TaxResolutionException("TAX_PROFILE_MISSING",actor.merchantId(),"No approved effective taxpayer profile");
        if (profile.getTaxpayerType() != TaxpayerType.HOUSEHOLD_BUSINESS ||
                profile.getCalculationMethod() != TaxCalculationMethod.DIRECT_METHOD ||
                profile.getDirectTaxBasis() != DirectTaxBasis.TURNOVER)
            throw new TaxResolutionException("TAX_METHOD_UNSUPPORTED",actor.merchantId(),"Only approved household turnover profiles supported here");
        var lines = new ArrayList<HouseholdTurnoverLineResult>();
        var seen = new HashSet<String>();
        BigDecimal gross=BigDecimal.ZERO,vatBase=BigDecimal.ZERO,pitBase=BigDecimal.ZERO,vat=BigDecimal.ZERO,pit=BigDecimal.ZERO;
        for (var line : request.activities()) {
            if (line == null || line.activityCode() == null || line.activityCode().isBlank() ||
                    line.activityCode().length()>64 || !seen.add(line.activityCode()) || line.grossTurnover() == null ||
                    line.grossTurnover().signum()<0 || line.grossTurnover().scale()>4 ||
                    line.grossTurnover().precision()-(long)line.grossTurnover().scale()>15) throw invalid();
            var vr=rule(actor.merchantId(),profile.getActiveProfileVersion(),line.activityCode(),TurnoverTaxComponent.VAT,request);
            var pr=rule(actor.merchantId(),profile.getActiveProfileVersion(),line.activityCode(),TurnoverTaxComponent.PERSONAL_INCOME_TAX,request);
            var vb=Boolean.TRUE.equals(vr.getApplicable()) ? line.grossTurnover() : BigDecimal.ZERO;
            var pb=Boolean.TRUE.equals(pr.getApplicable()) ? line.grossTurnover() : BigDecimal.ZERO;
            var vl=liability(line.grossTurnover(),vr); var pl=liability(line.grossTurnover(),pr);
            gross=gross.add(line.grossTurnover());vatBase=vatBase.add(vb);pitBase=pitBase.add(pb);vat=vat.add(vl);pit=pit.add(pl);
            lines.add(new HouseholdTurnoverLineResult(line.activityCode(),line.grossTurnover(),vb,pb,vl,pl,
                    vr.getRuleVersionId(),pr.getRuleVersionId(),vr.getLegalReference(),pr.getLegalReference(),
                    vr.getTaxBasePolicy()+":"+vr.getRoundingScale()+":"+vr.getRoundingMode(),
                    pr.getTaxBasePolicy()+":"+pr.getRoundingScale()+":"+pr.getRoundingMode()));
        }
        return new HouseholdTurnoverTaxResult(actor.merchantId(),request.storeId(),profile.getTaxpayerId(),
                profile.getActiveProfileVersion(),request.taxPointAt(),request.currencyCode(),gross,vatBase,pitBase,vat,pit,gross,lines);
    }

    private TurnoverTaxRuleVersion rule(String merchant,String profile,String activity,TurnoverTaxComponent component,HouseholdTurnoverTaxRequest req) {
        var matches=rules.findEffectiveApproved(merchant,profile,activity,component,req.taxPointAt());
        if (matches.size()!=1) throw new TaxResolutionException("NEEDS_LEGAL_REVIEW",merchant,"Exactly one approved activity/component rule required");
        var r=matches.getFirst();r.validate();
        if (r.getApprovalStatus()!=TaxProfileApprovalStatus.APPROVED || !merchant.equals(r.getMerchantId()) ||
                !profile.equals(r.getProfileVersionId()) || !activity.equals(r.getActivityCode()) || component!=r.getComponent() ||
                !req.currencyCode().equals(r.getCurrencyCode()) || req.taxPointAt().isBefore(r.getEffectiveFrom()) ||
                (r.getEffectiveTo()!=null && req.taxPointAt().isAfter(r.getEffectiveTo())))
            throw new TaxResolutionException("NEEDS_LEGAL_REVIEW",merchant,"Rule scope, approval, currency or period not verified");
        return r;
    }
    private BigDecimal liability(BigDecimal gross,TurnoverTaxRuleVersion rule) {
        return Boolean.TRUE.equals(rule.getApplicable())
                ? gross.multiply(rule.getRate()).setScale(rule.getRoundingScale(),rule.getRoundingMode()) : BigDecimal.ZERO;
    }
    private static TaxResolutionException invalid() { return new TaxResolutionException("TURNOVER_INPUT_INVALID","Valid activity-level gross turnover required"); }
}
