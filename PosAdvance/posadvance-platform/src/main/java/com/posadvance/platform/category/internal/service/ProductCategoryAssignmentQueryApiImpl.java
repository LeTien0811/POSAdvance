package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.category.internal.entity.ProductCategoryAssignment;
import com.posadvance.platform.category.internal.repository.ProductCategoryAssignmentRepository;
import com.posadvance.platform.common.exception.BusinessException;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductCategoryAssignmentQueryApiImpl
        implements ProductCategoryAssignmentQueryApi {

    private final ProductCategoryAssignmentRepository repository;

    @Override
    public List<ProductCategoryDto> getByCategoryId(String categoryId) {
        if (categoryId == null || categoryId.isBlank()) {
            return List.of();
        }
        return repository.findByCategoryId(categoryId).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    public List<ProductCategoryDto> getByCategoryIds(List<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return List.of();
        }
        return repository.findByCategoryIdIn(categoryIds).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    public List<ProductCategoryDto> getByProductId(String productId) {
        if (productId == null || productId.isBlank()) {
            return List.of();
        }
        return repository.findByProductId(productId).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    public List<ProductCategoryDto> getByProductIds(List<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        return repository.findByProductIn(productIds).stream()
                .map(this::toDto)
                .toList();
    }

    @Override 
    public boolean existsByProductId(String productId) {
        if (productId == null || productId.isEmpty()) {
            throw new BusinessException("ERROR_REQUEST", HttpStatus.FORBIDDEN);
        }
        return repository.existsByProductId(productId);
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
