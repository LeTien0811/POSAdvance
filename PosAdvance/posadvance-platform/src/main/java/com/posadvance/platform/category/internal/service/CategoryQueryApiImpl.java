package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.category.api.dto.SystemCategoryResponse;
import com.posadvance.platform.category.api.enums.ScopeEnum;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.category.internal.repository.MerchantCategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.category.internal.entity.MerchantCategoryAssignment;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.spi.CategoryLookupSpi;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class CategoryQueryApiImpl implements CategoryQueryApi {

    private final CategoryRepository repository;
    private final MerchantCategoryRepository merchantCategoryRepository;
    private final ProductCategoryAssignmentQueryApi productAssQuery;
    private final CurrentActorContextProvider catProvider;

    @Override
    public Page<CategoryResponse> searchForMerchant(String search, Pageable pageAble) {
        CurrentActorContext currentActor = catProvider.current();
        requireMerchantActor(currentActor);
        String keyword = normalizeKeyword(search);

        Page<Category> found = repository.searchForMerchant(currentActor.merchantId(), keyword, pageAble);
        List<String> cateIds = found.getContent().stream()
                .map(Category::getCategoryId)
                .toList();

        Map<String, Long> productCountByCategoryId = productAssQuery.getByCategoryIds(cateIds).stream()
                .collect(Collectors.groupingBy(ProductCategoryDto::categoryId, Collectors.counting()));

        return found.map(category -> toCategoryResponse(
                category,
                currentActor.merchantId(),
                productCountByCategoryId.getOrDefault(category.getCategoryId(), 0L)));
    }

    @Override
    public Page<SystemCategoryResponse> searchForSystem(String search, Pageable pageAble) {
        // CAT-08: system directory is for the System Actor only. The
        // @RequirePermission aspect only resolves merchant/group actors, so
        // this endpoint fails closed here instead. How a System Actor is
        // represented in CurrentActorContext is BLOCKED_DECISION (see report);
        // until then only an explicit SYSTEM scope/type passes.
        CurrentActorContext actor = catProvider.current();
        if (actor == null || !("SYSTEM".equals(actor.membershipScope())
                || "SYSTEM_MANAGER".equals(actor.membershipType())
                || "SYSTEM".equals(actor.membershipType()))) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        String keyword = normalizeKeyword(search);
        return repository.searchForSystem(keyword, pageAble)
                .map(this::toSystemCategoryResponse);
    }

    @Override
    public CategoryResponse detail(String categoryId) {
        if (categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = catProvider.current();
        requireMerchantActor(actor);
        Category category = repository.findByCategoryId(categoryId)
                .orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        // No existence leak across tenants: another Merchant's category
        // looks exactly like a missing one.
        if (!category.isInitialCategory()
                && !merchantCategoryRepository.existsByMerchantIdAndCategoryId(actor.merchantId(), categoryId)) {
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        long productCount = productAssQuery.getByCategoryId(categoryId).size();
        return toCategoryResponse(category, actor.merchantId(), productCount);
    }

    @Override
    public boolean existsById(String categoryId) {
        return categoryId != null && !categoryId.isBlank() && repository.existsById(categoryId);
    }

    @Override
    public void validateCategoryAccess(String categoryId, String merchantId) {
        if (categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        Category category = repository.findByCategoryId(categoryId)
                .orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        // Real ownership check (was: any non-blank merchantId passed).
        if (!category.isInitialCategory()
                && (merchantId == null || merchantId.isBlank()
                    || !merchantCategoryRepository.existsByMerchantIdAndCategoryId(merchantId, categoryId))) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    @Override
    public String getCategoryName(String categoryId) {
        return repository.findByCategoryId(categoryId)
                .map(Category::getName)
                .orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    @Override
    public Map<String, String> getCategoryNames(Collection<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return Map.of();
        }
        return repository.findAllById(categoryIds).stream()
                .collect(Collectors.toMap(Category::getCategoryId, Category::getName));
    }

    @Override
    public Map<String, CategoryLookupSpi.CategorySummary> getCategorySummaries(
            Collection<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return Map.of();
        }
        CurrentActorContext actor = catProvider.current();
        requireMerchantActor(actor);
        List<String> ids = categoryIds.stream()
                .filter(id -> id != null && !id.isBlank()).map(String::trim).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        // Category riêng chỉ hiển thị khi có quan hệ gán thật với Merchant
        // của actor; Category hệ thống dùng chung cho mọi Merchant.
        Set<String> assignedCategoryIds = merchantCategoryRepository.findByCategoryIdIn(ids).stream()
                .filter(assignment -> actor.merchantId().equals(assignment.getMerchantId()))
                .map(MerchantCategoryAssignment::getCategoryId)
                .collect(Collectors.toSet());
        return repository.findAllById(ids).stream()
                .filter(category -> category.isInitialCategory()
                        || assignedCategoryIds.contains(category.getCategoryId()))
                .collect(Collectors.toMap(Category::getCategoryId,
                        category -> new CategoryLookupSpi.CategorySummary(
                                category.getCategoryId(), category.getName())));
    }

    @Override
    public List<String> findCategoryIdsByActivityCode(String activityCode) {
        if (activityCode == null || activityCode.isBlank()) {
            return List.of();
        }
        return repository.findByActivityCode(activityCode).stream()
                .map(Category::getCategoryId)
                .toList();
    }

    private void requireMerchantActor(CurrentActorContext actor) {
        if (actor == null || actor.merchantId() == null || actor.merchantId().isBlank()
                || actor.membershipId() == null || actor.membershipId().isBlank()) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    private String normalizeKeyword(String search) {
        if (search == null || search.isBlank()) {
            return null;
        }
        // Escape LIKE wildcards; repository declares ESCAPE '\\'.
        return search.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private CategoryResponse toCategoryResponse(Category category, String merchantId, long productCount) {
        return CategoryResponse.builder()
                .categoryId(category.getCategoryId())
                .code(category.getCode())
                .scope(category.isInitialCategory() ? ScopeEnum.SYSTEM : ScopeEnum.MERCHANT)
                .merchantId(category.isInitialCategory() ? null : merchantId)
                .activityCode(category.getActivityCode())
                .name(category.getName())
                .description(category.getDescription())
                .status(category.getStatus())
                .sortOrder(category.getSortOrder())
                .version(category.getVersion())
                .productCount(productCount)
                .createdAt(category.getCreatedAt())
                .updatedAt(category.getUpdatedAt())
                .build();
    }

    private SystemCategoryResponse toSystemCategoryResponse(Category category) {
        return new SystemCategoryResponse(
                category.getCategoryId(),
                category.getCode(),
                category.getActivityCode(),
                category.getName(),
                category.getDescription(),
                category.getStatus(),
                category.getSortOrder(),
                category.isInitialCategory(),
                category.getVersion());
    }
}
