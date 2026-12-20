package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfile;
import com.posadvance.platform.accounting.internal.tax.resolver.TaxResolverImpl;
import com.posadvance.platform.accounting.internal.tax.strategy.CreditMethodTaxStrategy;
import com.posadvance.platform.accounting.internal.tax.strategy.DirectMethodTaxStrategy;
import com.posadvance.platform.accounting.internal.tax.strategy.TaxCalculationStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class TaxCalculationServiceImpl implements TaxCalculationService {

    private final TaxResolverImpl taxResolver;
    private final CreditMethodTaxStrategy creditMethodStrategy;
    private final DirectMethodTaxStrategy directMethodStrategy;

    @org.springframework.beans.factory.annotation.Autowired
    private com.posadvance.platform.accounting.internal.tax.repository.TaxDecisionStore checkoutTaxGuard;

    @Override
    public void requireEffectiveMethod(String merchant, Instant at, TaxCalculationMethod method) {
        checkoutTaxGuard.lock(merchant); // Same local transaction and Merchant lock as configuration.
        var now=checkoutTaxGuard.now(merchant);
        var profile=taxResolver.getProfile(merchant,now);
        if (profile==null || !profile.isEffectiveAt(now) || profile.getCalculationMethod()!=method)
            throw new TaxResolutionException("TAX_METHOD_MISMATCH",merchant,"Tax method changed after preparation.");
    }

    @Override
    public TaxQuoteResult calculateTaxQuote(TaxQuoteRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("TaxQuoteRequest must not be null");
        }

        Instant now = Instant.now();

        // 1. Check for Legacy Order Evaluation
        if (Boolean.TRUE.equals(request.getIsLegacyOrder())) {
            log.info("Handling legacy historical order without tax classification for merchantId={}", request.getMerchantId());
            BigDecimal preservedTotal = request.getHistoricalTotalAmount() != null
                    ? request.getHistoricalTotalAmount()
                    : BigDecimal.ZERO;

            return TaxQuoteResult.builder()
                    .quoteId(UUID.randomUUID().toString())
                    .merchantId(request.getMerchantId())
                    .storeId(request.getStoreId())
                    .taxpayerProfileVersion(null)
                    .policyVersion(request.getPolicyVersion())
                    .calculationMethod(null)
                    .calculationStatus(TaxCalculationStatus.UNCLASSIFIED_LEGACY)
                    .roundingPolicy(null)
                    .totalTaxableBase(null)
                    .totalVatAmount(null)
                    .totalNonTaxableAmount(null)
                    .totalOutsideScopeAmount(null)
                    .totalPayableAmount(preservedTotal)
                    .roundingDifference(BigDecimal.ZERO)
                    .lines(Collections.emptyList())
                    .taxBreakdowns(Collections.emptyList())
                    .quoteAt(request.getQuoteTimestamp() != null ? request.getQuoteTimestamp() : now)
                    .taxPointAt(request.getTaxPointAt() != null ? request.getTaxPointAt() : now)
                    .evaluatedAt(now)
                    .roundingEvidence("Legacy historical order preserved without VAT calculation. Status: UNCLASSIFIED_LEGACY.")
                    .build();
        }

        // 2. Validate Profile Existence
        Instant taxPoint = request.getTaxPointAt() != null ? request.getTaxPointAt()
                : (request.getQuoteTimestamp() != null ? request.getQuoteTimestamp() : now);
        TaxpayerProfile profile = taxResolver.getProfile(request.getMerchantId(), taxPoint);
        if (profile == null) {
            log.error("Fail-closed: Missing taxpayer profile for merchantId={}", request.getMerchantId());
            throw new TaxResolutionException("PROFILE_MISSING", request.getMerchantId(),
                    "Chưa cấu hình hồ sơ thuế cho merchant: " + request.getMerchantId());
        }

        if (!profile.isEffectiveAt(taxPoint)) {
            // TAX-UNLOCK-1: một mã duy nhất phía giỏ cho thiếu/chưa hiệu lực cấu hình.
            throw new TaxResolutionException("PROFILE_MISSING", request.getMerchantId(),
                    "Taxpayer profile is not effective at the tax point");
        }

        // The Merchant taxpayer profile owns the legal method; quote pricing cannot override it.
        TaxCalculationMethod method = profile.getCalculationMethod();
        if (method == null) {
            throw new TaxResolutionException("TAX_METHOD_MISSING", request.getMerchantId(),
                    "Taxpayer calculation method has not been configured");
        }
        if (request.getCalculationMethod() != null && request.getCalculationMethod() != method) {
            throw new TaxResolutionException("TAX_METHOD_MISMATCH", request.getMerchantId(),
                    "Requested calculation method differs from the Merchant taxpayer profile");
        }

        // TAX-UNLOCK-1: trực tiếp lưu được cấu hình nhưng chưa mở bán POS đợt này;
        // chặn rõ ràng, không âm thầm dùng công thức khấu trừ hay strategy trực tiếp.
        if (method == TaxCalculationMethod.DIRECT_METHOD && !request.isDirectTurnoverPos()) {
            throw new TaxResolutionException("DIRECT_METHOD_NOT_YET_ENABLED", request.getMerchantId(),
                    "Phương pháp trực tiếp chưa mở bán tại POS ở đợt này");
        }

        TaxCalculationStrategy strategy = switch (method) {
            case CREDIT_METHOD -> creditMethodStrategy;
            case DIRECT_METHOD -> directMethodStrategy;
        };

        // 4. Delegate to Strategy
        return strategy.calculate(request, profile, taxResolver);
    }
}

