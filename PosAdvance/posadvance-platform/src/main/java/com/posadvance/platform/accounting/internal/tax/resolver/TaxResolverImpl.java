package com.posadvance.platform.accounting.internal.tax.resolver;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.domain.TaxPolicyVersion;
import com.posadvance.platform.accounting.internal.tax.domain.TaxRule;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import com.posadvance.platform.accounting.internal.tax.repository.TaxpayerProfileVersionRepository;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Deterministic, fail-closed implementation of TaxResolver.
 * Enforces merchant profile validity, policy temporal bounds, approved rule verification,
 * and multi-tenant isolation.
 */
@Slf4j
@Component
public class TaxResolverImpl implements TaxResolver {

    private final TaxpayerProfileVersionRepository profileVersions;
    private final com.posadvance.platform.accounting.internal.tax.repository.TaxDecisionStore decisions;

    /** Isolated in-process compatibility harness, never selected by Spring. */
    public TaxResolverImpl() { this.profileVersions = null; this.decisions=null; }

    /** Legacy in-process persistence fixture only; Spring always uses the decision-backed constructor. */
    public TaxResolverImpl(TaxpayerProfileVersionRepository profileVersions) {
        this.profileVersions = Objects.requireNonNull(profileVersions);
        this.decisions=null;
    }

    @Autowired
    public TaxResolverImpl(TaxpayerProfileVersionRepository profileVersions,
            com.posadvance.platform.accounting.internal.tax.repository.TaxDecisionStore decisions) {
        this.profileVersions=Objects.requireNonNull(profileVersions);
        this.decisions=Objects.requireNonNull(decisions);
    }

    private final Map<String, TaxpayerProfile> profiles = new ConcurrentHashMap<>();
    private final Map<String, TaxPolicyVersion> policies = new ConcurrentHashMap<>();
    private final Map<String, List<TaxRule>> rulesByProduct = new ConcurrentHashMap<>();

    public void registerProfile(TaxpayerProfile profile) {
        if (profileVersions != null) throw new IllegalStateException("Persistent profiles cannot be overridden in memory");
        if (profile != null && profile.getMerchantId() != null) {
            profiles.put(profile.getMerchantId(), profile);
        }
    }

    public void registerPolicy(TaxPolicyVersion policy) {
        if (policy != null && policy.getPolicyCode() != null) {
            policies.put(policy.getPolicyCode(), policy);
        }
    }

    public void registerRule(TaxRule rule) {
        if (rule == null) {
            return;
        }
        String productKey = rule.getTargetProductId() != null
                ? rule.getTargetProductId()
                : rule.getProductClassificationCode();

        if (productKey != null) {
            rulesByProduct.computeIfAbsent(productKey, k -> new ArrayList<>()).add(rule);
        }
    }

    public void clearAll() {
        profiles.clear();
        policies.clear();
        rulesByProduct.clear();
    }

    public TaxpayerProfile getProfile(String merchantId) {
        return getProfile(merchantId, Instant.now());
    }

    public TaxpayerProfile getProfile(String merchantId, Instant at) {
        if (merchantId == null || merchantId.isBlank() || at == null) {
            throw new TaxResolutionException("TAX_PROFILE_MISSING", "Merchant and tax point are required");
        }
        if (profileVersions == null) return profiles.get(merchantId);
        if (decisions != null) {
            var entries=decisions.effective(merchantId,at);
            if (entries.size()>1) throw new TaxResolutionException("TAX_PROFILE_OVERLAP",merchantId,"Conflicting timeline intervals");
            if (entries.isEmpty()) return null;
            var entry=entries.getFirst();
            if (!entry.contains(at)) throw new TaxResolutionException("TAX_PROFILE_INVALID",merchantId,"Invalid effective interval");
            var version=profileVersions.findByProfileVersionIdAndMerchantId(entry.profileVersionId(),merchantId)
                    .orElseThrow(() -> new TaxResolutionException("TAX_PROFILE_MISSING",merchantId,"Timeline revision unavailable"));
            if (!merchantId.equals(version.getMerchantId())) throw new TaxResolutionException("TAX_PROFILE_INVALID",merchantId,"Invalid revision tenant");
            return version.toEffectiveProfile(entry.effectiveFrom(),entry.effectiveTo());
        }
        var matches = profileVersions.findEffectiveApproved(merchantId, at);
        if (matches.size() > 1) {
            throw new TaxResolutionException("TAX_PROFILE_OVERLAP", merchantId, "Overlapping taxpayer versions");
        }
        if (matches.isEmpty()) return null;
        var version = matches.getFirst();
        if (!merchantId.equals(version.getMerchantId()) || version.getEffectiveFrom() == null ||
                at.isBefore(version.getEffectiveFrom()) ||
                (version.getEffectiveTo() != null && !at.isBefore(version.getEffectiveTo()))) {
            throw new TaxResolutionException("TAX_PROFILE_INVALID", merchantId, "Invalid taxpayer version scope or period");
        }
        return version.toProfile();
    }

    @Override
    public TaxRuleDto resolveRule(String merchantId, String merchantProductId, Instant timestamp, String policyVersion) {
        if (timestamp == null) {
            timestamp = Instant.now();
        }

        // 1. Verify Taxpayer Profile
        TaxpayerProfile profile = getProfile(merchantId, timestamp);
        if (profile == null) {
            log.error("Fail-closed: Missing taxpayer profile for merchantId={}", merchantId);
            throw new TaxResolutionException("TAX_PROFILE_MISSING", merchantId,
                    "Chưa cấu hình hồ sơ thuế hoặc người nộp thuế không tồn tại: " + merchantId);
        }
        if (!profile.isEffectiveAt(timestamp)) {
            log.error("Fail-closed: Taxpayer profile expired or inactive for merchantId={}", merchantId);
            throw new TaxResolutionException("TAX_PROFILE_MISSING", merchantId,
                    "Hồ sơ thuế của merchant đã hết hạn hoặc tạm dừng: " + merchantId);
        }

        // 2. Verify Tax Policy Version & Effective Bounds
        TaxPolicyVersion policy = policies.get(policyVersion);
        if (policy == null || !policy.isEffectiveAt(timestamp)) {
            log.error("Fail-closed: Policy version {} is not effective at timestamp {}", policyVersion, timestamp);
            throw new TaxResolutionException("TAX_POLICY_NOT_EFFECTIVE", merchantId,
                    "Chính sách thuế đã hết hiệu lực hoặc chưa có hiệu lực: " + policyVersion + " (timestamp=" + timestamp + ")");
        }

        // 3. Resolve Candidate Rules
        if (merchantProductId == null || merchantProductId.isBlank()) {
            throw new TaxResolutionException("TAX_CLASSIFICATION_MISSING", merchantId,
                    "Thiếu thông tin nhận diện sản phẩm hoặc mã phân loại thuế");
        }

        List<TaxRule> candidates = rulesByProduct.getOrDefault(merchantProductId, Collections.emptyList());
        List<TaxRule> matchingRules = new ArrayList<>();

        for (TaxRule r : candidates) {
            // Tenant check: rule must be either system-wide (merchantId == null) or match calling merchantId
            boolean tenantMatch = r.getMerchantId() == null || r.getMerchantId().equals(merchantId);
            boolean policyMatch = r.getPolicyVersionCode() == null || r.getPolicyVersionCode().equalsIgnoreCase(policyVersion);
            boolean timeMatch = r.isEffectiveAt(timestamp);

            if (tenantMatch && policyMatch && timeMatch) {
                matchingRules.add(r);
            }
        }

        if (matchingRules.isEmpty()) {
            log.warn("Fail-closed: No tax rule found for merchant={}, product={}, policy={}", merchantId, merchantProductId, policyVersion);
            throw new TaxResolutionException("TAX_RULE_NOT_FOUND", merchantId,
                    "Không tìm thấy quy tắc thuế phù hợp cho sản phẩm: " + merchantProductId);
        }

        // 4. Ambiguity Check
        if (matchingRules.size() > 1) {
            // Check if multiple matching rules have different rates or categories
            TaxRule first = matchingRules.get(0);
            boolean identical = matchingRules.stream().allMatch(r ->
                    r.getVatRate().compareTo(first.getVatRate()) == 0 &&
                    r.getTaxCategory() == first.getTaxCategory() &&
                    Objects.equals(r.getIsTaxInclusive(), first.getIsTaxInclusive()));

            if (!identical) {
                log.error("Fail-closed: Ambiguous tax rules for product={}, matches count={}", merchantProductId, matchingRules.size());
                throw new TaxResolutionException("TAX_RULE_AMBIGUOUS", merchantId,
                        "Phát hiện nhiều quy tắc thuế mâu thuẫn cho sản phẩm " + merchantProductId);
            }
        }

        TaxRule selectedRule = matchingRules.get(0);

        // 5. Strict Legal Approval Check
        if (!selectedRule.isApproved()) {
            log.error("Fail-closed: Rule {} has unapproved status {}", selectedRule.getRuleId(), selectedRule.getApprovalStatus());
            throw new TaxResolutionException("TAX_RULE_NOT_APPROVED", merchantId,
                    "Quy tắc thuế " + selectedRule.getRuleId() + " chưa được phê duyệt (Trạng thái: " + selectedRule.getApprovalStatus() + ")");
        }

        return TaxRuleDto.builder()
                .ruleId(selectedRule.getRuleId())
                .ruleVersion(selectedRule.getRuleVersion())
                .productCategoryId(selectedRule.getProductClassificationCode())
                .taxCategory(selectedRule.getTaxCategory())
                .taxRateCode(selectedRule.getTaxRateCode())
                .vatRate(selectedRule.getVatRate())
                .isTaxInclusive(selectedRule.getIsTaxInclusive())
                .legalReference(selectedRule.getLegalProvisionRef())
                .legalProvisionRefs(selectedRule.getLegalProvisionRefs() != null ? selectedRule.getLegalProvisionRefs() : Collections.emptyList())
                .approvalStatus(selectedRule.getApprovalStatus())
                .isApproved(selectedRule.isApproved())
                .effectiveFrom(selectedRule.getEffectiveFrom())
                .effectiveTo(selectedRule.getEffectiveTo())
                .build();
    }
}

