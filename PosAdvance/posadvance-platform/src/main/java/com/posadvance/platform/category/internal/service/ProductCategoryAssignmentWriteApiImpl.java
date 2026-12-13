package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.ProductCategoryAssignmentWriteApi;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.category.internal.entity.ProductCategoryAssignment;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.category.internal.repository.MerchantCategoryRepository;
import com.posadvance.platform.category.internal.repository.ProductCategoryAssignmentRepository;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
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
public class ProductCategoryAssignmentWriteApiImpl implements ProductCategoryAssignmentWriteApi {

    private final ProductCategoryAssignmentRepository repository;
    private final CategoryRepository categoryRepository;
    private final MerchantCategoryRepository merchantCategoryRepository;
    private final MerchantProductQueryApi merchantProductQueryApi;
    private final CurrentActorContextProvider catProvider;

    @Override
    @Transactional
    public ProductCategoryDto createProductAssignmnent(String productId, String categoryId) {
        if (isNullOrBlank(productId) || isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();
        requireAssignable(actor, productId.trim(), categoryId.trim());
        // CAT-06 / DEC-CAT-01: exactly one current Category per Product.
        if (repository.existsByProductId(productId.trim())) {
            throw new BusinessException("PRODUCT_CATEGORY_ALREADY_ASSIGNED", HttpStatus.CONFLICT);
        }

        ProductCategoryAssignment saved = repository.save(ProductCategoryAssignment.builder()
                .product(productId.trim())
                .categoryId(categoryId.trim())
                .createdById(actor.membershipId())
                .updatedById(actor.membershipId())
                .build());

        return toDto(saved);
    }

    @Override
    @Transactional
    public ProductCategoryDto updateProductAssignmnent(ProductCategoryDto request) {
        if (request == null || isNullOrBlank(request.productCategoryId())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();

        ProductCategoryAssignment assignment = repository.findById(request.productCategoryId())
                .orElseThrow(() -> new BusinessException("PRODUCT_CATEGORY_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND));
        // The existing link must belong to the actor's merchant product;
        // moving a link must not retarget it to another tenant's product.
        if (!merchantProductQueryApi.existsProduct(actor.merchantId(), assignment.getProduct())) {
            throw new BusinessException("PRODUCT_CATEGORY_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        String targetCategoryId = isNullOrBlank(request.categoryId())
                ? assignment.getCategoryId() : request.categoryId().trim();
        requireAssignable(actor, assignment.getProduct(), targetCategoryId);
        assignment.setCategoryId(targetCategoryId);
        assignment.setUpdatedById(actor.membershipId());

        return toDto(assignment);
    }

    private CurrentActorContext requireMerchantActor() {
        CurrentActorContext actor = catProvider.current();
        if (actor == null || isNullOrBlank(actor.merchantId()) || isNullOrBlank(actor.membershipId())
                || "STORE".equals(actor.membershipScope())) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private void requireAssignable(CurrentActorContext actor, String productId, String categoryId) {
        if (!merchantProductQueryApi.existsProduct(actor.merchantId(), productId)) {
            throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        var category = categoryRepository.findByCategoryId(categoryId)
                .orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equals(category.getStatus())) {
            throw new BusinessException("CATEGORY_INACTIVE", HttpStatus.BAD_REQUEST);
        }
        if (!category.isInitialCategory()
                && !merchantCategoryRepository.existsByMerchantIdAndCategoryId(actor.merchantId(), categoryId)) {
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
    }

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private ProductCategoryDto toDto(ProductCategoryAssignment entity) {
        return new ProductCategoryDto(
                entity.getProductCategoryAssignmentId(),
                entity.getCategoryId(),
                entity.getProduct(),
                entity.getCreatedById(),
                entity.getUpdatedById(),
                toInstant(entity.getCreatedAt()),
                toInstant(entity.getUpdatedAt()));
    }

    private Instant toInstant(LocalDateTime dateTime) {
        return dateTime == null ? null : dateTime.atZone(ZoneId.systemDefault()).toInstant();
    }
}
