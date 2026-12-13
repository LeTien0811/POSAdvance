package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfileVersion;
import com.posadvance.platform.accounting.internal.tax.repository.TaxpayerProfileVersionRepository;
import com.posadvance.platform.accounting.internal.tax.resolver.TaxResolverImpl;
import com.posadvance.platform.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly=true)
public class MerchantTaxProfileService {
    private final TaxProfileAccess access;
    private final TaxpayerProfileVersionRepository versions;
    private final TaxResolverImpl resolver;

    public Page<TaxProfileVersionResponse> history(int page, int size) {
        var actor = access.require(TaxPermissions.TAX_PROFILE_VIEW);
        if (page < 0 || size < 1 || size > 100) throw new BusinessException("Invalid page",HttpStatus.BAD_REQUEST);
        return versions.findByMerchantId(actor.merchantId(),PageRequest.of(page,size,
                Sort.by("createdAt").descending().and(Sort.by("profileVersionId")))).map(TaxpayerProfileVersion::response);
    }

    public TaxProfileVersionResponse inheritedAtStore(String storeId, Instant at) {
        var actor = access.require(TaxPermissions.TAX_PROFILE_VIEW);
        access.requireStore(actor,storeId);
        if (at == null) throw new BusinessException("Tax point is required",HttpStatus.BAD_REQUEST);
        // Resolve through the same fail-closed authoritative path used by Tax Calculation.
        var profile = resolver.getProfile(actor.merchantId(),at);
        if (profile == null) throw new TaxResolutionException("TAX_PROFILE_MISSING",actor.merchantId(),"No approved effective Merchant profile");
        return versions.findByProfileVersionIdAndMerchantId(profile.getActiveProfileVersion(),actor.merchantId())
                .orElseThrow(() -> new TaxResolutionException("TAX_PROFILE_MISSING","Profile unavailable")).response()
                .effectiveView(profile.getEffectiveFrom(),profile.getEffectiveTo());
    }

    @Transactional
    public TaxProfileVersionResponse appendDraft(TaxProfileDraftRequest request, String previousVersionId, UUID requestId) {
        var actor = access.require(previousVersionId == null ? TaxPermissions.TAX_PROFILE_MANAGEMENT : TaxPermissions.TAX_PROFILE_MANAGEMENT);
        if (request == null) throw new BusinessException("Draft request required",HttpStatus.BAD_REQUEST);
        if (requestId == null) throw new BusinessException("Idempotency-Key is required",HttpStatus.BAD_REQUEST);
        String version = versionId(actor.merchantId(),actor.membershipId(),actor.keycloakUserId(),requestId);
        var draft = TaxpayerProfileVersion.builder().profileVersionId(version).versionNumber(version)
                .merchantId(actor.merchantId()).taxpayerId(request.taxpayerId()).taxCode(request.taxCode())
                .legalName(request.legalName()).taxpayerType(request.taxpayerType()).calculationMethod(request.calculationMethod())
                .directTaxBasis(request.directTaxBasis()).vatRegistered(request.vatRegistered()).roundingPolicy(request.roundingPolicy())
                .vatPricePolicy(request.defaultVatPricePolicy()).effectiveFrom(request.effectiveFrom()).effectiveTo(request.effectiveTo())
                .approvalStatus(TaxProfileApprovalStatus.DRAFT).supersedesVersionId(previousVersionId)
                .changedBy(actor.keycloakUserId()).changeReason(request.changeReason()).createdAt(Instant.now()).build();
        draft.validate();
        var replay = versions.findByProfileVersionIdAndMerchantId(version,actor.merchantId());
        if (replay.isPresent()) {
            var existing = replay.get();
            var original = new TaxProfileDraftRequest(existing.getTaxpayerId(),existing.getTaxCode(),existing.getLegalName(),
                    existing.getTaxpayerType(),existing.getCalculationMethod(),existing.getDirectTaxBasis(),
                    existing.getVatRegistered(),existing.getRoundingPolicy(),existing.getVatPricePolicy(),
                    existing.getEffectiveFrom(),existing.getEffectiveTo(),existing.getChangeReason());
            if (!actor.merchantId().equals(existing.getMerchantId()) || !actor.keycloakUserId().equals(existing.getChangedBy()) ||
                    !request.equals(original) || !java.util.Objects.equals(previousVersionId,existing.getSupersedesVersionId()))
                throw new BusinessException("Idempotency key already used for a different tax draft",HttpStatus.CONFLICT);
            return existing.response();
        }
        if (previousVersionId != null) {
            var previous = versions.findByProfileVersionIdAndMerchantId(previousVersionId,actor.merchantId())
                    .orElseThrow(() -> new BusinessException("Tax draft not found",HttpStatus.NOT_FOUND));
            if (previous.getApprovalStatus() != TaxProfileApprovalStatus.DRAFT)
                throw new BusinessException("Approved or inactive evidence cannot be edited",HttpStatus.CONFLICT);
        }
        return versions.saveAndFlush(draft).response();
    }
    private static String versionId(String merchant,String membership,String user,UUID key) {
        String material = java.util.stream.Stream.of(merchant,membership,user,key.toString())
                .map(value -> value.length()+":"+value).collect(java.util.stream.Collectors.joining());
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(material.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable",ex);
        }
    }
}
