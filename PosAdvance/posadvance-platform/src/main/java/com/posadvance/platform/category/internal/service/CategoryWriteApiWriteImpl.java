package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.CategoryWriteApi;
import com.posadvance.platform.category.api.dto.CategoryReplacementPreview;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;
import com.posadvance.platform.category.api.enums.ScopeEnum;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.CleanNewEntityUtils;
import lombok.RequiredArgsConstructor;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor 
public class CategoryWriteApiWriteImpl implements CategoryWriteApi {

    private final CategoryRepository categoryRepository;
    private final CurrentActorContextProvider catProvider;
    private final ProductCategoryDependencyApi productCategoryDependencyApi;

    @Override
    @Transactional
    public void useInitialCategory(String categoryId) {
        if (categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        requireMerchantActor();
        Category category = categoryRepository.findByCategoryId(categoryId)
                .orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));

        if (!category.isInitialCategory()) {
            throw new BusinessException("CATEGORY_NOT_INITIAL", HttpStatus.BAD_REQUEST);
        }
        if (!"ACTIVE".equals(category.getStatus())) {
            throw new BusinessException("CATEGORY_INACTIVE", HttpStatus.BAD_REQUEST);
        }
        // Commit 1 Category đợt 1 (V5_137): mô hình adopt đã dứt điểm.
        // Category SYSTEM dùng trực tiếp, endpoint này giữ tương thích FE
        // hiện hữu dưới dạng no-op an toàn: xác thực như cũ nhưng tuyệt đối
        // không insert dòng ownership/adopt vào merchant_categories_assignment.
        // Gỡ hẳn endpoint ở Commit 2c/6 khi FE hết caller.
    }

    @Override
    @Transactional
    public CategoryResponse createCategory(ManagerCategoryMerchantRequest request) {
        if (request == null || isNullOrBlank(request.code()) || isNullOrBlank(request.name())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();
        String code = CleanNewEntityUtils.cleanField(request.code());
        // CAT-02: merchant categories must not use the SYS_ prefix, and code
        // uniqueness is scoped to the owning Merchant (not global).
        if (code != null && code.toUpperCase(java.util.Locale.ROOT).startsWith("SYS_")) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        if (categoryRepository.existsMerchantCategoryCode(actor.merchantId(), code)) {
            throw new BusinessException("CATEGORY_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }

        // Commit 1 Category đợt 1: owner_merchant_id là nguồn ownership duy
        // nhất, lấy từ WorkingContext đã xác thực; không dual-write dòng
        // ownership vào merchant_categories_assignment. Partial unique
        // (owner_merchant_id, lower(code)) ở DB là chốt race trùng mã:
        // flush ngay để map vi phạm thành 409, không lộ Merchant sở hữu mã.
        Category saved;
        try {
            saved = categoryRepository.saveAndFlush(Category.builder()
                    .code(code)
                    .activityCode(CleanNewEntityUtils.cleanField(request.activityCode()))
                    .name(CleanNewEntityUtils.cleanField(request.name()))
                    .description(CleanNewEntityUtils.cleanField(request.description()))
                    .status(normalizeStatus(request.status()))
                    .sortOrder(request.sortOrder() != null ? request.sortOrder() : 0)
                    .initialCategory(false)
                    .ownerMerchantId(actor.merchantId())
                    .build());
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("CATEGORY_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }

        return toCategoryResponse(saved, actor.merchantId());
    }

    @Override
    @Transactional
    public CategoryResponse updateCategory(ManagerCategoryMerchantRequest request, String categoryId) {
        if (request == null || isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();
        Category category = lockCategory(categoryId);

        if (category.isInitialCategory()) {
            throw new BusinessException("CANNOT_MODIFY_SYSTEM_CATEGORY", HttpStatus.FORBIDDEN);
        }
        requireOwned(actor, category);
        // Optimistic locking: client gửi phiên bản đã đọc; lệch nghĩa là
        // danh mục đã bị sửa ở nơi khác, không ghi đè âm thầm.
        if (request.expectedVersion() != null
                && !request.expectedVersion().equals(category.getVersion())) {
            throw new BusinessException("CATEGORY_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        // CAT-02: code is immutable in a normal update.
        if (!isNullOrBlank(request.code())
                && !request.code().trim().equalsIgnoreCase(category.getCode())) {
            throw new BusinessException("CATEGORY_CODE_IMMUTABLE", HttpStatus.BAD_REQUEST);
        }
        category.setActivityCode(CleanNewEntityUtils.checkFieldUpdate(request.activityCode(), category.getActivityCode()));
        category.setName(CleanNewEntityUtils.checkFieldUpdate(request.name(), category.getName()));
        category.setDescription(CleanNewEntityUtils.checkFieldUpdate(request.description(), category.getDescription()));
        if (!isNullOrBlank(request.status())) {
            String newStatus = normalizeStatus(request.status());
            // Không cho tắt danh mục còn sản phẩm qua đường update; phải dùng thay thế.
            if ("INACTIVE".equals(newStatus) && !"INACTIVE".equals(category.getStatus())) {
                requireNoAssignedProducts(actor, categoryId);
            }
            category.setStatus(newStatus);
        }
        if (request.sortOrder() != null) {
            category.setSortOrder(request.sortOrder());
        }

        return toCategoryResponse(category, actor.merchantId());
    }

    @Override
    @Transactional
    public void inActiveCategory(String categoryId) {
        updateStatus(categoryId, "INACTIVE");
    }

    @Override
    @Transactional
    public void activeCategory(String categoryId) {
        updateStatus(categoryId, "ACTIVE");
    }

    @Override
    @Transactional(readOnly = true)
    public CategoryReplacementPreview previewReplacement(String categoryId) {
        if (isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();
        Category category = categoryRepository.findByCategoryId(categoryId)
                .orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (category.isInitialCategory()) {
            throw new BusinessException("CANNOT_MODIFY_SYSTEM_CATEGORY", HttpStatus.FORBIDDEN);
        }
        requireOwned(actor, category);
        // Chỉ đếm trong phạm vi Merchant của WorkingContext trên
        // assignment canonical, tách ACTIVE/INACTIVE như lúc chuyển
        // thật (replace chuyển cả hai); không đọc mirror category_id.
        var counts = productCategoryDependencyApi.countMerchantProductsByCategory(
                actor.merchantId(), categoryId);
        return CategoryReplacementPreview.of(
                categoryId, counts.activeCount(), counts.inactiveCount());
    }

    @Override
    @Transactional
    public int replaceAndInactivate(String categoryId, String replacementCategoryId) {
        if (isNullOrBlank(categoryId) || isNullOrBlank(replacementCategoryId)
                || categoryId.equals(replacementCategoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();
        // Khóa cả hai hàng theo thứ tự categoryId để tránh deadlock khi
        // hai replacement ngược chiều chạy đồng thời.
        String firstId = categoryId.compareTo(replacementCategoryId) < 0 ? categoryId : replacementCategoryId;
        String secondId = firstId.equals(categoryId) ? replacementCategoryId : categoryId;
        Category first = lockCategory(firstId);
        Category second = lockCategory(secondId);
        Category category = firstId.equals(categoryId) ? first : second;
        Category replacement = firstId.equals(categoryId) ? second : first;
        if (category.isInitialCategory()) {
            throw new BusinessException("CANNOT_MODIFY_SYSTEM_CATEGORY", HttpStatus.FORBIDDEN);
        }
        requireOwned(actor, category);
        // Danh mục thay thế phải là SYSTEM dùng trực tiếp (không adopt, từ
        // Commit 1) hoặc thuộc chính Merchant, và đang ACTIVE.
        requireOwned(actor, replacement);
        if (!"ACTIVE".equals(replacement.getStatus())) {
            throw new BusinessException("CATEGORY_INACTIVE", HttpStatus.BAD_REQUEST);
        }
        // Chuyển toàn bộ Product của Merchant (ACTIVE + INACTIVE) qua
        // contract Product trên assignment canonical trong cùng
        // transaction; merchant chỉ từ WorkingContext. Thứ tự khóa:
        // Category nguồn/đích FOR UPDATE tăng dần ở trên -> Product
        // tăng dần trong reassignAllMerchantProducts (chống AB-BA).
        int moved = productCategoryDependencyApi.reassignAllMerchantProducts(
                actor.merchantId(), categoryId, replacementCategoryId);
        category.setStatus("INACTIVE");
        return moved;
    }

    @Override
    @Transactional
    public void lockActiveCategory(String merchantId, String categoryId) {
        if (isNullOrBlank(merchantId) || isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // FOR SHARE (Commit 2a, đổi từ FOR UPDATE): trạng thái đọc được
        // là trạng thái đã khóa, tắt/thay thế đồng thời (FOR UPDATE)
        // phải chờ transaction gán sản phẩm kết thúc, nhưng nhiều
        // request cùng gắn một Category SYSTEM không xếp hàng lẫn nhau.
        // @Transactional mặc định REQUIRED nên khóa tham gia transaction
        // của caller và giữ tới khi transaction đó kết thúc. Caller gọi
        // trước khi khóa/ghi Product (Category -> Product).
        Category category = categoryRepository.findByCategoryIdForShare(categoryId.trim())
                .orElseThrow(() -> new BusinessException(
                        "CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equals(category.getStatus())) {
            throw new BusinessException("CATEGORY_INACTIVE", HttpStatus.BAD_REQUEST);
        }
        if (!category.isInitialCategory()
                && !merchantId.trim().equals(category.getOwnerMerchantId())) {
            // Không lộ tồn tại danh mục của Merchant khác.
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
    }

    private Category lockCategory(String categoryId) {
        return categoryRepository.findByCategoryIdForUpdate(categoryId)
                .orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    private void updateStatus(String categoryId, String status) {
        if (isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();
        Category category = lockCategory(categoryId);
        if (category.isInitialCategory()) {
            throw new BusinessException("CANNOT_MODIFY_SYSTEM_CATEGORY", HttpStatus.FORBIDDEN);
        }
        requireOwned(actor, category);
        // Tắt danh mục còn sản phẩm bị chặn: dùng replace-and-inactivate để
        // chuyển sản phẩm sang danh mục thay thế trong cùng transaction.
        if ("INACTIVE".equals(status) && !"INACTIVE".equals(category.getStatus())) {
            requireNoAssignedProducts(actor, categoryId);
        }
        category.setStatus(status);
    }

    private long countAssignedProducts(CurrentActorContext actor, String categoryId) {
        // Tổng ACTIVE + INACTIVE trên assignment canonical: còn bất kỳ
        // Product nào của Merchant gắn Category thì chặn ngưng trực
        // tiếp, phải đi replace-and-inactivate.
        return productCategoryDependencyApi
                .countMerchantProductsByCategory(actor.merchantId(), categoryId)
                .totalCount();
    }

    private void requireNoAssignedProducts(CurrentActorContext actor, String categoryId) {
        if (countAssignedProducts(actor, categoryId) > 0) {
            throw new BusinessException(
                    "CATEGORY_HAS_PRODUCTS_USE_REPLACEMENT", HttpStatus.CONFLICT);
        }
    }

    private CurrentActorContext requireMerchantActor() {
        CurrentActorContext actor = catProvider.current();
        if (actor == null || isNullOrBlank(actor.merchantId()) || isNullOrBlank(actor.membershipId())) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        // CAT-02/CAT-05: Store actors read/use catalog, they do not mutate it.
        if ("STORE".equals(actor.membershipScope())) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    /**
     * Ownership đọc từ {@code categories.owner_merchant_id} (Commit 1
     * Category đợt 1). Category SYSTEM dùng trực tiếp không cần adopt nên
     * qua được kiểm tra này; các luồng sửa/ngưng vẫn chặn SYSTEM tường minh
     * bằng CANNOT_MODIFY_SYSTEM_CATEGORY trước khi gọi tới đây. Chỉ
     * replacement target được hưởng nhánh SYSTEM.
     */
    private void requireOwned(CurrentActorContext actor, Category category) {
        if (!category.isInitialCategory()
                && !actor.merchantId().equals(category.getOwnerMerchantId())) {
            // No existence leak across tenants.
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
    }

    private String normalizeStatus(String status) {
        if (isNullOrBlank(status)) {
            return "ACTIVE";
        }
        String normalized = status.trim().toUpperCase(java.util.Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private CategoryResponse toCategoryResponse(Category category, String merchantId) {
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
                .productCount(0L)
                .createdAt(category.getCreatedAt())
                .updatedAt(category.getUpdatedAt())
                .build();
    }
}
