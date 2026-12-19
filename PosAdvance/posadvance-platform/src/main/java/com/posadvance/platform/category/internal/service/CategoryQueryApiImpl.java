package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.category.api.dto.SystemCategoryResponse;
import com.posadvance.platform.category.api.enums.ScopeEnum;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import com.posadvance.platform.product.api.spi.CategoryLookupSpi;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class CategoryQueryApiImpl implements CategoryQueryApi {

    /** Giới hạn an toàn danh mục chọn được trả một lần cho POS/tạo Product. */
    static final int MAX_ACTIVE_CATALOG_CATEGORIES = 500;

    private final CategoryRepository repository;
    private final ProductCategoryDependencyApi productCategoryDependencyApi;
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

        // productCount = Product ACTIVE của đúng Merchant (Commit 2a):
        // một query GROUP BY qua contract Product trên assignment
        // canonical, guard rỗng trong implementation, không đếm xuyên
        // tenant như cách gom assignment cũ, zero N+1 theo trang.
        Map<String, Long> productCountByCategoryId = productCategoryDependencyApi
                .countProductsByCategoryIdsForMerchant(currentActor.merchantId(), cateIds);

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
                && !actor.merchantId().equals(category.getOwnerMerchantId())) {
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        long productCount = productCategoryDependencyApi
                .countProductsByCategoryIdsForMerchant(actor.merchantId(), List.of(categoryId))
                .getOrDefault(categoryId, 0L);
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
                    || !merchantId.trim().equals(category.getOwnerMerchantId()))) {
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
    public Map<String, CategorySummaryView> findSummariesByIds(
            Collection<String> categoryIds) {
        List<String> ids = normalizeIds(categoryIds);
        if (ids.isEmpty()) {
            // Guard rỗng/null/toàn blank: Map.of(), không SQL IN ().
            return Map.of();
        }
        CurrentActorContext actor = catProvider.current();
        requireMerchantActor(actor);
        // Một query projection duy nhất, scope SYSTEM/owner ngay trong
        // SQL; Category riêng của Merchant khác bị loại khỏi kết quả.
        return repository.findSummariesByIdsForMerchant(actor.merchantId(), ids).stream()
                .collect(Collectors.toMap(CategorySummaryView::categoryId, view -> view));
    }

    @Override
    public List<CategorySummaryView> findActiveCatalogCategoriesForMerchant(String merchantId) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return repository.findActiveCatalogCategoriesForMerchant(
                merchantId.trim(), PageRequest.of(0, MAX_ACTIVE_CATALOG_CATEGORIES));
    }

    @Override
    @Transactional
    public void lockAndValidateSelectableCategory(String merchantId, String categoryId,
                                                  boolean requireSystemOnly) {
        if (merchantId == null || merchantId.isBlank()
                || categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // FOR SHARE trong transaction của caller (REQUIRED, ghi đè
        // readOnly của class): khóa giữ tới hết transaction tạo/sửa/
        // adopt nên ngưng/sửa Category (FOR UPDATE) không chen giữa,
        // nhưng nhiều request cùng gắn Category SYSTEM không xếp hàng
        // lẫn nhau. Caller phải gọi trước khi khóa/ghi Product
        // (Category -> Product, chống AB-BA với replace-and-inactivate).
        Category category = repository.findByCategoryIdForShare(categoryId.trim())
                .orElseThrow(() -> new BusinessException(
                        "CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!category.isInitialCategory()
                && !merchantId.trim().equals(category.getOwnerMerchantId())) {
            // Không lộ tồn tại Category riêng của Merchant khác.
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        if (requireSystemOnly && !category.isInitialCategory()) {
            throw new BusinessException("CATEGORY_NOT_SYSTEM", HttpStatus.BAD_REQUEST);
        }
        if (!"ACTIVE".equals(category.getStatus())) {
            throw new BusinessException("CATEGORY_INACTIVE", HttpStatus.BAD_REQUEST);
        }
    }

    @Override
    public Map<String, CategoryLookupSpi.CategorySummary> getCategorySummaries(
            Collection<String> categoryIds) {
        // Mở rộng từ contract cũ, không tạo API trùng: cùng một query
        // projection/scope/guard rỗng của findSummariesByIds, caller
        // Inventory hiện tại giữ nguyên chữ ký và semantics.
        return findSummariesByIds(categoryIds).values().stream()
                .collect(Collectors.toMap(CategorySummaryView::categoryId,
                        view -> new CategoryLookupSpi.CategorySummary(
                                view.categoryId(), view.name())));
    }

    private List<String> normalizeIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return ids.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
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
                .merchantId(category.isInitialCategory() ? null : category.getOwnerMerchantId())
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
