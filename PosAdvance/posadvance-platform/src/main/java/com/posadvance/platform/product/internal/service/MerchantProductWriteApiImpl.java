package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.MerchantProductWriteApi;
import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MerchantProductWriteApiImpl implements MerchantProductWriteApi {

    private final MerchantProductAssignmentRepository assignmentRepository;
    private final ProductRepository productRepository;
    private final CurrentActorContextProvider catProvider;

    @Override
    @Transactional
    public void assignProduct(String merchantId, String productId) {
        if (isNullOrBlank(merchantId) || isNullOrBlank(productId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        requireSameMerchant(merchantId);
        if (!productRepository.existsById(productId)) {
            throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        if (assignmentRepository.existsByMerchantIdAndProductId(merchantId, productId)) {
            return;
        }
        CurrentActorContext actor = catProvider.current();
        assignmentRepository.save(MerchantProductAssignment.builder()
                .merchantId(merchantId.trim())
                .productId(productId.trim())
                .createdBy(actor.membershipId())
                .updatedBy(actor.membershipId())
                .build());
    }

    @Override
    @Transactional
    public void unassignProduct(String merchantId, String productId) {
        if (isNullOrBlank(merchantId) || isNullOrBlank(productId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        requireSameMerchant(merchantId);
        MerchantProductAssignment assignment = assignmentRepository.findByMerchantIdAndProductId(merchantId, productId)
                .orElseThrow(() -> new BusinessException("MERCHANT_PRODUCT_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND));
        assignmentRepository.delete(assignment);
    }

    private void requireSameMerchant(String merchantId) {
        CurrentActorContext actor = catProvider.current();
        if (actor == null || isNullOrBlank(actor.merchantId())
                || !actor.merchantId().equals(merchantId.trim())) {
            throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }
}
