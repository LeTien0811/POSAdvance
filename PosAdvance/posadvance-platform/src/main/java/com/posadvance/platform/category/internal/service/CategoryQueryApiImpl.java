package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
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
    private final OrganizationBranchApi organizationBranchApi;

    @Override
    public Page<CategoryResponse> search(String search, String status, String source,
                                         String merchantId, Pageable pageAble) {
        return search(search, status, source, merchantId, pageAble, null, null);
    }

    @Override
    public Page<CategoryResponse> search(String search, String status, String source,
                                         String merchantId, Pageable pageAble,
                                         String contextType, String contextId) {
        CategoryWorkingContext context = CategoryWorkingContext.resolve(
                catProvider.current(), contextType, contextId, organizationBranchApi);
        String keyword = normalizeKeyword(search);
        String statusFilter = normalizeStatusFilter(status);
        String sourceFilter = normalizeSourceFilter(source);

        // Ma trận mục 4.2: ownerMerchantId là Merchant mà Category
        // riêng + productCount được tính theo; countMerchantId null
        // nghĩa productCount null (GROUP tab SYSTEM chưa chọn con).
        String ownerMerchantId;
        String countMerchantId;
        boolean includeSystem = !"MERCHANT".equals(sourceFilter);
        boolean includeOwn = !"SYSTEM".equals(sourceFilter);
        boolean ownActiveOnly = context.isStore();
        if (context.isGroup()) {
            String childMerchantId = resolveGroupChildMerchant(context, merchantId);
            if (childMerchantId == null && "MERCHANT".equals(sourceFilter)) {
                // Tab doanh nghiệp ở GROUP phải chọn Merchant con mới
                // nạp danh sách riêng; không tự chọn Merchant đầu tiên.
                throw new BusinessException(
                        "Chọn một Chuỗi Kinh Doanh thuộc Hệ Thống Kinh Doanh để xem danh mục riêng của chuỗi đó.",
                        HttpStatus.BAD_REQUEST, "CATEGORY_MERCHANT_FILTER_REQUIRED");
            }
            ownerMerchantId = childMerchantId;
            countMerchantId = childMerchantId;
            includeOwn = includeOwn && childMerchantId != null;
        } else {
            // MERCHANT/STORE: Merchant từ WorkingContext đã xác thực,
            // bỏ qua merchantId client gửi.
            ownerMerchantId = context.merchantId();
            countMerchantId = context.merchantId();
        }

        // Lọc context/status/nguồn/keyword trong SQL trước phân trang.
        Page<Category> found = repository.searchForContext(
                ownerMerchantId, includeSystem, includeOwn, ownActiveOnly,
                keyword, statusFilter, pageAble);
        List<String> cateIds = found.getContent().stream()
                .map(Category::getCategoryId)
                .toList();

        // productCount = Product ACTIVE của đúng Merchant (một query
        // GROUP BY qua contract Product, guard rỗng trong
        // implementation, zero N+1); chưa có Merchant để đếm thì null
        // và không bắn query đếm.
        Map<String, Long> counted = countMerchantId == null
                ? Map.of()
                : productCategoryDependencyApi.countProductsByCategoryIdsForMerchant(
                        countMerchantId, cateIds);
        Map<String, Long> productCountByCategoryId = counted == null ? Map.of() : counted;

        return found.map(category -> context.toResponse(
                category,
                countMerchantId == null ? null
                        : productCountByCategoryId.getOrDefault(
                                category.getCategoryId(), 0L)));
    }

    @Override
    public Page<CategoryResponse> searchForMerchant(String search, Pageable pageAble) {
        return search(search, null, null, null, pageAble);
    }

    @Override
    public CategoryResponse detail(String categoryId) {
        return detail(categoryId, null);
    }

    @Override
    public CategoryResponse detail(String categoryId, String merchantId) {
        return detail(categoryId, merchantId, null, null);
    }

    @Override
    public CategoryResponse detail(String categoryId, String merchantId,
                                   String contextType, String contextId) {
        if (categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CategoryWorkingContext context = CategoryWorkingContext.resolve(
                catProvider.current(), contextType, contextId, organizationBranchApi);
        Category category = repository.findByCategoryId(categoryId.trim())
                .orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        requireVisible(context, category);

        // Merchant để đếm productCount: GROUP theo Merchant con đã
        // validate (chưa chọn + Category SYSTEM -> null; Category
        // riêng thì đếm theo chính Merchant sở hữu thuộc Group),
        // MERCHANT/STORE theo Merchant của WorkingContext.
        String countMerchantId;
        if (context.isGroup()) {
            String childMerchantId = resolveGroupChildMerchant(context, merchantId);
            countMerchantId = childMerchantId != null ? childMerchantId
                    : (category.isInitialCategory() ? null : category.getOwnerMerchantId());
        } else {
            countMerchantId = context.merchantId();
        }
        Long productCount = null;
        if (countMerchantId != null) {
            Map<String, Long> counts = productCategoryDependencyApi
                    .countProductsByCategoryIdsForMerchant(
                            countMerchantId, List.of(category.getCategoryId()));
            productCount = counts == null ? 0L
                    : counts.getOrDefault(category.getCategoryId(), 0L);
        }
        return context.toResponse(category, productCount);
    }

    /**
     * Hiển thị theo ma trận: SYSTEM chỉ ACTIVE ở đường Customer;
     * Category riêng chỉ Merchant sở hữu (MERCHANT mọi trạng thái,
     * STORE chỉ ACTIVE) hoặc Merchant con thuộc Group. Ngoài phạm vi
     * trả 404 như không tồn tại (anti-enumeration).
     */
    private void requireVisible(CategoryWorkingContext context, Category category) {
        if (category.isInitialCategory()) {
            if (!"ACTIVE".equals(category.getStatus())) {
                throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
            }
            return;
        }
        boolean visible;
        if (context.isGroup()) {
            visible = organizationBranchApi.findActiveMerchantIdsInGroup(context.groupId())
                    .contains(category.getOwnerMerchantId());
        } else if (context.isStore()) {
            visible = context.merchantId().equals(category.getOwnerMerchantId())
                    && "ACTIVE".equals(category.getStatus());
        } else {
            visible = context.merchantId().equals(category.getOwnerMerchantId());
        }
        if (!visible) {
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
    }

    /**
     * Merchant con được lọc ở GROUP là bộ lọc client chọn, không phải
     * tenant claim: bắt buộc thuộc Group của WorkingContext (qua API
     * module Merchant sở hữu), ngoài Group trả 404 không lộ tồn tại.
     */
    private String resolveGroupChildMerchant(CategoryWorkingContext context, String merchantId) {
        if (merchantId == null || merchantId.isBlank()) {
            return null;
        }
        String childMerchantId = merchantId.trim();
        if (!organizationBranchApi.findActiveMerchantIdsInGroup(context.groupId())
                .contains(childMerchantId)) {
            throw new BusinessException("CATEGORY_MERCHANT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return childMerchantId;
    }

    private String normalizeStatusFilter(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String normalizeSourceFilter(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        String normalized = source.trim().toUpperCase(Locale.ROOT);
        if (!"SYSTEM".equals(normalized) && !"MERCHANT".equals(normalized)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return normalized;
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
        return findSummariesByIdsForMerchant(actor.merchantId(), ids);
    }

    @Override
    public Map<String, CategorySummaryView> findSummariesByIdsForMerchant(
            String merchantId, Collection<String> categoryIds) {
        List<String> ids = normalizeIds(categoryIds);
        if (ids.isEmpty() || merchantId == null || merchantId.isBlank()) {
            return Map.of();
        }
        // Mot query projection, scope SYSTEM/owner ngay trong SQL;
        // Category rieng cua Merchant khac bi loai khoi ket qua.
        return repository.findSummariesByIdsForMerchant(merchantId.trim(), ids)
                .stream()
                .collect(Collectors.toMap(CategorySummaryView::categoryId,
                        view -> view));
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
    public Map<String, CategorySummaryView> findSystemSummariesByIds(
            Collection<String> categoryIds) {
        List<String> ids = normalizeIds(categoryIds);
        if (ids.isEmpty()) {
            return Map.of();
        }
        return repository.findSystemSummariesByIds(ids).stream()
                .collect(Collectors.toMap(CategorySummaryView::categoryId, view -> view));
    }

    @Override
    @Transactional
    public void lockAndValidateSystemCategory(String categoryId) {
        if (categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // FOR SHARE trong transaction caller: ngung/sua Category
        // (FOR UPDATE) khong chen giua kiem tra va ghi assignment mau.
        Category category = repository.findByCategoryIdForShare(categoryId.trim())
                .orElseThrow(() -> new BusinessException(
                        "CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!category.isInitialCategory()) {
            // Category rieng cua Merchant: 404 anti-enumeration.
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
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
        // locate() literal trong repository: %/_ của từ khóa là ký tự
        // thường, không escape kiểu LIKE.
        return search.trim().toLowerCase(Locale.ROOT);
    }

}
