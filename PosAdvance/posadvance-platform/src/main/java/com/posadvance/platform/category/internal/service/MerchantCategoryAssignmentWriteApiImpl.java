package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.MerchantCategoryAssignmentWriteApi;
import com.posadvance.platform.category.api.dto.MerchantCategoryDto;
import com.posadvance.platform.category.internal.entity.MerchantCategoryAssignment;
import com.posadvance.platform.category.internal.repository.MerchantCategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.CleanNewEntityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Service
@RequiredArgsConstructor
public class MerchantCategoryAssignmentWriteApiImpl implements MerchantCategoryAssignmentWriteApi {

    private final MerchantCategoryRepository repository;
    private final CurrentActorContextProvider catProvider;

    @Override
    @Transactional
    public MerchantCategoryDto createMerchantAssignment(String merchantId, String categoryId) {
        if (isNullOrBlank(merchantId) || isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = catProvider.current();
        requireSameMerchant(actor, merchantId);
        if (repository.existsByMerchantIdAndCategoryId(merchantId.trim(), categoryId.trim())) {
            throw new BusinessException("MERCHANT_CATEGORY_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }

        MerchantCategoryAssignment saved = repository.save(MerchantCategoryAssignment.builder()
                .merchantId(merchantId.trim())
                .categoryId(categoryId.trim())
                .createdById(actor.membershipId())
                .updatedById(actor.membershipId())
                .build());

        return toDto(saved);
    }

    @Override
    @Transactional
    public MerchantCategoryDto updateMerchantAssignment(MerchantCategoryDto request) {
        if (request == null || isNullOrBlank(request.merchantCategoryId())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = catProvider.current();

        MerchantCategoryAssignment assignment = repository.findById(request.merchantCategoryId())
                .orElseThrow(() -> new BusinessException("MERCHANT_CATEGORY_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND));
        requireSameMerchant(actor, assignment.getMerchantId());
        if (!isNullOrBlank(request.merchantId())) {
            requireSameMerchant(actor, request.merchantId());
        }
        // Ownership cannot be transferred through this update.
        assignment.setMerchantId(assignment.getMerchantId());
        assignment.setCategoryId(CleanNewEntityUtils.checkFieldUpdate(request.categoryId(), assignment.getCategoryId()));
        assignment.setUpdatedById(actor.membershipId());

        return toDto(assignment);
    }

    private void requireSameMerchant(CurrentActorContext actor, String merchantId) {
        if (actor == null || isNullOrBlank(actor.merchantId())
                || merchantId == null || !actor.merchantId().equals(merchantId.trim())) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private MerchantCategoryDto toDto(MerchantCategoryAssignment entity) {
        return new MerchantCategoryDto(
                entity.getMerchantCategoryAssignmentId(),
                entity.getCategoryId(),
                entity.getMerchantId(),
                entity.getCreatedById(),
                entity.getUpdatedById(),
                toInstant(entity.getCreatedAt()),
                toInstant(entity.getUpdatedAt()));
    }

    private Instant toInstant(LocalDateTime dateTime) {
        return dateTime == null ? null : dateTime.atZone(ZoneId.systemDefault()).toInstant();
    }
}
