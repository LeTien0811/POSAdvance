package com.posadvance.platform.category.internal.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.category.api.CategoryWriteApi;
import com.posadvance.platform.category.api.dto.CategoryCopyCustomizeRequest;
import com.posadvance.platform.category.api.dto.CategoryReplacementPreview;
import com.posadvance.platform.category.api.dto.CategoryReplacementRequest;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.CategoryStatusRequest;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.CleanNewEntityUtils;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;

import lombok.RequiredArgsConstructor;

/**
 * Ghi Category phía Customer theo ma trận WorkingContext (Commit 4/7,
 * 2c Category đợt 1, mục 4.2-4.4): chỉ MERCHANT ghi, GROUP/STORE bị
 * 403 kèm lý do tiếng Việt; SYSTEM không sửa/ngưng ở đường này (403),
 * Category riêng của Merchant khác 404 anti-enumeration. Mã SYS_ bị
 * 400 khi Merchant tạo/copy, mã bất biến khi sửa, expectedVersion bắt
 * buộc trên update/status/replace (thiếu 400, lệch 409), reason tùy
 * chọn tối đa 500. Mọi mutation ghi category_change_audit cùng
 * transaction qua CategoryAuditWriter dùng chung với luồng System.
 */
@Service
@RequiredArgsConstructor
public class CategoryWriteApiWriteImpl implements CategoryWriteApi {

    private final CategoryRepository categoryRepository;
    private final CurrentActorContextProvider catProvider;
    private final ProductCategoryDependencyApi productCategoryDependencyApi;
    private final CategoryAuditWriter auditWriter;
    private final OrganizationBranchApi organizationBranchApi;

    @Override
    @Transactional
    public CategoryResponse createCategory(ManagerCategoryMerchantRequest request) {
        return createCategory(request, null, null);
    }

    @Override
    @Transactional
    public CategoryResponse createCategory(ManagerCategoryMerchantRequest request,
                                           String contextType, String contextId) {
        if (request == null || isNullOrBlank(request.code()) || isNullOrBlank(request.name())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CategoryWorkingContext context = requireWritableContext(contextType, contextId);
        String code = CleanNewEntityUtils.cleanField(request.code());
        requireMerchantCode(code);
        validateMetadata(CleanNewEntityUtils.cleanField(request.name()),
                request.activityCode(), code);
        if (categoryRepository.existsMerchantCategoryCode(context.merchantId(), code)) {
            throw new BusinessException("CATEGORY_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        Category saved = saveNewCategory(context, code, request.name(),
                request.description(), request.activityCode(),
                normalizeStatus(request.status()), request.sortOrder());
        auditWriter.write(context.membershipId(), "CUSTOMER", context.type(),
                context.contextId(), "CREATE", null, saved, null, null, null);
        return context.toResponse(saved, 0L);
    }

    @Override
    @Transactional
    public CategoryResponse updateCategory(ManagerCategoryMerchantRequest request,
                                           String categoryId) {
        return updateCategory(request, categoryId, null, null);
    }

    @Override
    @Transactional
    public CategoryResponse updateCategory(ManagerCategoryMerchantRequest request,
                                           String categoryId,
                                           String contextType, String contextId) {
        if (request == null || isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CategoryWorkingContext context = requireWritableContext(contextType, contextId);
        String reason = normalizeReason(request.reason());
        // Khóa FOR UPDATE trước, rồi mới kiểm tra expectedVersion trên
        // trạng thái đã khóa (thứ tự khóa mục 4.4).
        Category category = lockCategory(categoryId.trim());
        requireOwnCategory(context, category);
        requireExpectedVersion(request.expectedVersion(), category);
        // Mã bất biến sau tạo; gửi mã khác là 400 (kể cả mã SYS_).
        if (!isNullOrBlank(request.code())
                && !request.code().trim().equalsIgnoreCase(category.getCode())) {
            throw new BusinessException("CATEGORY_CODE_IMMUTABLE", HttpStatus.BAD_REQUEST);
        }
        Category before = copyOf(category);
        String newName = CleanNewEntityUtils.checkFieldUpdate(
                request.name(), category.getName());
        validateMetadata(newName, request.activityCode(), null);
        category.setActivityCode(CleanNewEntityUtils.checkFieldUpdate(
                request.activityCode(), category.getActivityCode()));
        category.setName(newName);
        category.setDescription(CleanNewEntityUtils.checkFieldUpdate(
                request.description(), category.getDescription()));
        if (!isNullOrBlank(request.status())) {
            String newStatus = normalizeStatus(request.status());
            // Không tắt danh mục còn sản phẩm qua update; dùng
            // replace-and-inactivate. Đếm lại sau khi giữ FOR UPDATE.
            if ("INACTIVE".equals(newStatus) && !"INACTIVE".equals(category.getStatus())) {
                requireNoAssignedProducts(context, category.getCategoryId());
            }
            category.setStatus(newStatus);
        }
        if (request.sortOrder() != null) {
            category.setSortOrder(request.sortOrder());
        }
        Category saved = categoryRepository.saveAndFlush(category);
        auditWriter.write(context.membershipId(), "CUSTOMER", context.type(),
                context.contextId(), "UPDATE", before, saved, null, null, reason);
        return context.toResponse(saved, productCount(context, saved.getCategoryId()));
    }

    @Override
    @Transactional
    public CategoryResponse changeStatus(String categoryId, CategoryStatusRequest request) {
        return changeStatus(categoryId, request, null, null);
    }

    @Override
    @Transactional
    public CategoryResponse changeStatus(String categoryId, CategoryStatusRequest request,
                                         String contextType, String contextId) {
        if (request == null || isNullOrBlank(request.status())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return updateStatus(categoryId, normalizeStatus(request.status()),
                request.reason(), request.expectedVersion(), contextType, contextId);
    }

    @Override
    @Transactional
    public CategoryResponse inActiveCategory(String categoryId, CategoryStatusRequest request) {
        return inActiveCategory(categoryId, request, null, null);
    }

    @Override
    @Transactional
    public CategoryResponse inActiveCategory(String categoryId, CategoryStatusRequest request,
                                             String contextType, String contextId) {
        return updateStatus(categoryId, "INACTIVE",
                request == null ? null : request.reason(),
                request == null ? null : request.expectedVersion(), contextType, contextId);
    }

    @Override
    @Transactional
    public CategoryResponse activeCategory(String categoryId, CategoryStatusRequest request) {
        return activeCategory(categoryId, request, null, null);
    }

    @Override
    @Transactional
    public CategoryResponse activeCategory(String categoryId, CategoryStatusRequest request,
                                           String contextType, String contextId) {
        return updateStatus(categoryId, "ACTIVE",
                request == null ? null : request.reason(),
                request == null ? null : request.expectedVersion(), contextType, contextId);
    }

    @Override
    @Transactional
    public CategoryResponse copyCustomize(String categoryId,
                                          CategoryCopyCustomizeRequest request) {
        return copyCustomize(categoryId, request, null, null);
    }

    @Override
    @Transactional
    public CategoryResponse copyCustomize(String categoryId,
                                          CategoryCopyCustomizeRequest request,
                                          String contextType, String contextId) {
        if (isNullOrBlank(categoryId) || request == null
                || isNullOrBlank(request.code()) || isNullOrBlank(request.name())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CategoryWorkingContext context = requireWritableContext(contextType, contextId);
        String code = CleanNewEntityUtils.cleanField(request.code());
        requireMerchantCode(code);
        validateMetadata(CleanNewEntityUtils.cleanField(request.name()),
                request.activityCode(), code);
        if (categoryRepository.existsMerchantCategoryCode(context.merchantId(), code)) {
            throw new BusinessException("CATEGORY_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        // Nguồn SYSTEM khóa FOR SHARE trong transaction: ngưng/sửa
        // SYSTEM (FOR UPDATE) không chen giữa kiểm tra và chuyển sản
        // phẩm, nhiều Merchant cùng copy một nguồn không xếp hàng.
        // Thứ tự khóa Category -> Product như mục 4.4.
        Category source = categoryRepository.findByCategoryIdForShare(categoryId.trim())
                .orElseThrow(() -> new BusinessException(
                        "CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!source.isInitialCategory()) {
            if (!context.merchantId().equals(source.getOwnerMerchantId())) {
                throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
            }
            throw new BusinessException(
                    "Chỉ tùy chỉnh bản sao từ danh mục hệ thống.",
                    HttpStatus.BAD_REQUEST, "CATEGORY_COPY_SOURCE_NOT_SYSTEM");
        }
        if (!"ACTIVE".equals(source.getStatus())) {
            throw new BusinessException("CATEGORY_INACTIVE", HttpStatus.BAD_REQUEST);
        }
        Category before = copyOf(source);
        Category saved = saveNewCategory(context, code, request.name(),
                request.description(), request.activityCode(), "ACTIVE",
                request.sortOrder());
        // Khử trùng productIds đầu vào (bỏ null/rỗng); chỉ chuyển các
        // Product được chọn qua reassignSelectedProducts (rỗng -> 0).
        // Lẫn Product ngoài Merchant/không gắn nguồn thì contract
        // Product ném lỗi và rollback toàn bộ, kể cả bản sao vừa tạo.
        List<String> selectedProductIds = deduplicate(request.productIds());
        int moved = productCategoryDependencyApi.reassignSelectedProducts(
                context.merchantId(), source.getCategoryId(),
                saved.getCategoryId(), selectedProductIds);
        auditWriter.write(context.membershipId(), "CUSTOMER", context.type(),
                context.contextId(), "COPY_CUSTOMIZE", before, saved,
                null, moved, null);
        CategoryResponse response = context.toResponse(
                saved, productCount(context, saved.getCategoryId()));
        response.setMovedProductCount(moved);
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public CategoryReplacementPreview previewReplacement(String categoryId) {
        return previewReplacement(categoryId, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public CategoryReplacementPreview previewReplacement(String categoryId,
                                                         String contextType, String contextId) {
        if (isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CategoryWorkingContext context = requireWritableContext(contextType, contextId);
        Category category = categoryRepository.findByCategoryId(categoryId.trim())
                .orElseThrow(() -> new BusinessException(
                        "CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        requireOwnCategory(context, category);
        // Chỉ đếm trong phạm vi Merchant của WorkingContext trên
        // assignment canonical, tách ACTIVE/INACTIVE như lúc chuyển
        // thật (replace chuyển cả hai).
        var counts = productCategoryDependencyApi.countMerchantProductsByCategory(
                context.merchantId(), category.getCategoryId());
        return CategoryReplacementPreview.of(
                category.getCategoryId(), counts.activeCount(), counts.inactiveCount());
    }

    @Override
    @Transactional
    public int replaceAndInactivate(String categoryId, CategoryReplacementRequest request) {
        return replaceAndInactivate(categoryId, request, null, null);
    }

    @Override
    @Transactional
    public int replaceAndInactivate(String categoryId, CategoryReplacementRequest request,
                                    String contextType, String contextId) {
        if (isNullOrBlank(categoryId) || request == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CategoryWorkingContext context = requireWritableContext(contextType, contextId);
        String reason = normalizeReason(request.reason());
        String sourceId = categoryId.trim();
        String replacementId = isNullOrBlank(request.replacementCategoryId())
                ? null : request.replacementCategoryId().trim();
        if (sourceId.equals(replacementId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // Thứ tự khóa toàn cục mục 4.4: Category theo categoryId tăng
        // dần (cả nguồn và đích) -> expectedVersion -> Product tăng
        // dần trong reassignAllMerchantProducts -> đếm lại -> audit.
        Category category;
        Category replacement = null;
        if (replacementId == null) {
            category = lockCategory(sourceId);
        } else if (sourceId.compareTo(replacementId) < 0) {
            category = lockCategory(sourceId);
            replacement = lockCategory(replacementId);
        } else {
            replacement = lockCategory(replacementId);
            category = lockCategory(sourceId);
        }
        requireOwnCategory(context, category);
        requireExpectedVersion(request.expectedVersion(), category);
        if (replacement != null) {
            // Đích SYSTEM ACTIVE dùng trực tiếp (không adopt) hoặc
            // riêng của chính Merchant; đích của Merchant khác 404.
            if (!replacement.isInitialCategory()
                    && !context.merchantId().equals(replacement.getOwnerMerchantId())) {
                throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
            }
            if (!"ACTIVE".equals(replacement.getStatus())) {
                throw new BusinessException("CATEGORY_INACTIVE", HttpStatus.BAD_REQUEST);
            }
        }
        Category before = copyOf(category);
        int moved;
        if (replacement == null) {
            // Không chọn đích chỉ được khi không còn Product nào của
            // Merchant gắn nguồn; còn Product thì bắt chọn đích.
            if (countAssignedProducts(context, sourceId) > 0) {
                throw new BusinessException(
                        "Chọn danh mục thay thế đang hoạt động trước khi ngừng danh mục này.",
                        HttpStatus.BAD_REQUEST, "CATEGORY_REPLACEMENT_REQUIRED");
            }
            moved = 0;
        } else {
            moved = productCategoryDependencyApi.reassignAllMerchantProducts(
                    context.merchantId(), sourceId, replacementId);
            // Đếm lại trước INACTIVE: không còn Product nào của
            // Merchant trỏ vào danh mục sắp ngưng.
            if (countAssignedProducts(context, sourceId) > 0) {
                throw new BusinessException(
                        "CATEGORY_REPLACEMENT_INCOMPLETE", HttpStatus.CONFLICT);
            }
        }
        category.setStatus("INACTIVE");
        Category saved = categoryRepository.saveAndFlush(category);
        auditWriter.write(context.membershipId(), "CUSTOMER", context.type(),
                context.contextId(), "REPLACE_AND_INACTIVATE", before, saved,
                replacementId, moved, reason);
        return moved;
    }

    @Override
    @Transactional
    public void lockActiveCategory(String merchantId, String categoryId) {
        if (isNullOrBlank(merchantId) || isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // FOR SHARE (Commit 2a): trạng thái đọc được là trạng thái đã
        // khóa, tắt/thay thế đồng thời (FOR UPDATE) phải chờ
        // transaction gán sản phẩm kết thúc, nhưng nhiều request cùng
        // gắn một Category SYSTEM không xếp hàng lẫn nhau. Caller gọi
        // trước khi khóa/ghi Product (Category -> Product).
        Category category = categoryRepository.findByCategoryIdForShare(categoryId.trim())
                .orElseThrow(() -> new BusinessException(
                        "CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equals(category.getStatus())) {
            throw new BusinessException("CATEGORY_INACTIVE", HttpStatus.BAD_REQUEST);
        }
        if (!category.isInitialCategory()
                && !merchantId.trim().equals(category.getOwnerMerchantId())) {
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
    }

    private CategoryResponse updateStatus(String categoryId, String status,
                                          String rawReason, Long expectedVersion,
                                          String contextType, String contextId) {
        if (isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CategoryWorkingContext context = requireWritableContext(contextType, contextId);
        String reason = normalizeReason(rawReason);
        Category category = lockCategory(categoryId.trim());
        requireOwnCategory(context, category);
        requireExpectedVersion(expectedVersion, category);
        if (status.equals(category.getStatus())) {
            // Đã ở trạng thái đích: idempotent, không bump version,
            // không ghi audit cho mutation không xảy ra.
            return context.toResponse(category, productCount(context, category.getCategoryId()));
        }
        // Tắt danh mục còn sản phẩm bị chặn: dùng replace-and-inactivate.
        // Đếm lại sau khi giữ FOR UPDATE.
        if ("INACTIVE".equals(status)) {
            requireNoAssignedProducts(context, category.getCategoryId());
        }
        Category before = copyOf(category);
        category.setStatus(status);
        Category saved = categoryRepository.saveAndFlush(category);
        auditWriter.write(context.membershipId(), "CUSTOMER", context.type(),
                context.contextId(), "STATUS_CHANGE", before, saved, null, null, reason);
        return context.toResponse(saved, productCount(context, saved.getCategoryId()));
    }

    /**
     * Tạo Category riêng: owner_merchant_id là nguồn ownership duy
     * nhất lấy từ WorkingContext, không dual-write assignment. Partial
     * unique (owner_merchant_id, lower(code)) là chốt race trùng mã:
     * flush ngay để map vi phạm thành 409, không lộ Merchant sở hữu mã.
     */
    private Category saveNewCategory(CategoryWorkingContext context, String code,
                                     String name, String description,
                                     String activityCode, String status,
                                     Integer sortOrder) {
        try {
            return categoryRepository.saveAndFlush(Category.builder()
                    .code(code)
                    .activityCode(CleanNewEntityUtils.cleanField(activityCode))
                    .name(CleanNewEntityUtils.cleanField(name))
                    .description(CleanNewEntityUtils.cleanField(description))
                    .status(status)
                    .sortOrder(sortOrder != null ? sortOrder : 0)
                    .initialCategory(false)
                    .ownerMerchantId(context.merchantId())
                    .build());
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("CATEGORY_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
    }

    private CategoryWorkingContext requireWritableContext(String contextType, String contextId) {
        CategoryWorkingContext context = CategoryWorkingContext.resolve(
                catProvider.current(), contextType, contextId, organizationBranchApi);
        context.requireWritable();
        return context;
    }

    /**
     * Category thao tác ghi phải là riêng của chính Merchant: SYSTEM
     * nhìn thấy nhưng cấm sửa/ngưng (403 kèm lý do), của Merchant khác
     * 404 anti-enumeration.
     */
    private void requireOwnCategory(CategoryWorkingContext context, Category category) {
        if (category.isInitialCategory()) {
            throw new BusinessException(
                    "Không sửa hoặc ngừng danh mục hệ thống ở cổng doanh nghiệp; "
                            + "dùng Tùy chỉnh bản sao để tạo bản riêng.",
                    HttpStatus.FORBIDDEN, "CANNOT_MODIFY_SYSTEM_CATEGORY");
        }
        if (!context.merchantId().equals(category.getOwnerMerchantId())) {
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
    }

    private void requireExpectedVersion(Long expectedVersion, Category category) {
        // Thiếu/null 400, lệch phiên bản hiện tại 409 (mục 4.4).
        if (expectedVersion == null) {
            throw new BusinessException(
                    "CATEGORY_EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (!expectedVersion.equals(category.getVersion())) {
            throw new BusinessException(
                    "CATEGORY_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
    }

    private void requireMerchantCode(String code) {
        // SYS_ dành riêng SYSTEM: Merchant tạo/copy dùng mã SYS_
        // (không phân biệt hoa/thường) bị 400.
        if (code != null && code.toUpperCase(Locale.ROOT).startsWith("SYS_")) {
            throw new BusinessException(
                    "Mã danh mục của doanh nghiệp không được bắt đầu bằng SYS_.",
                    HttpStatus.BAD_REQUEST, "CATEGORY_CODE_SYS_PREFIX_FORBIDDEN");
        }
    }

    private String normalizeReason(String reason) {
        // Merchant Portal: reason tùy chọn; gửi thì trim, tối đa 500.
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String trimmed = reason.trim();
        if (trimmed.length() > 500) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private List<String> deduplicate(List<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String productId : productIds) {
            if (productId != null && !productId.isBlank()) {
                unique.add(productId.trim());
            }
        }
        return List.copyOf(unique);
    }

    private long productCount(CategoryWorkingContext context, String categoryId) {
        var counts = productCategoryDependencyApi
                .countProductsByCategoryIdsForMerchant(
                        context.merchantId(), List.of(categoryId));
        return counts == null ? 0L : counts.getOrDefault(categoryId, 0L);
    }

    private Category lockCategory(String categoryId) {
        return categoryRepository.findByCategoryIdForUpdate(categoryId)
                .orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    private long countAssignedProducts(CategoryWorkingContext context, String categoryId) {
        return productCategoryDependencyApi
                .countMerchantProductsByCategory(context.merchantId(), categoryId)
                .totalCount();
    }

    private void requireNoAssignedProducts(CategoryWorkingContext context, String categoryId) {
        if (countAssignedProducts(context, categoryId) > 0) {
            throw new BusinessException(
                    "CATEGORY_HAS_PRODUCTS_USE_REPLACEMENT", HttpStatus.CONFLICT);
        }
    }

    private void validateMetadata(String name, String activityCode, String code) {
        if (name == null || name.length() > 120
                || (code != null && code.length() > 64)
                || (activityCode != null && activityCode.trim().length() > 50)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
    }

    private Category copyOf(Category category) {
        return Category.builder()
                .categoryId(category.getCategoryId())
                .code(category.getCode())
                .activityCode(category.getActivityCode())
                .name(category.getName())
                .description(category.getDescription())
                .status(category.getStatus())
                .sortOrder(category.getSortOrder())
                .initialCategory(category.isInitialCategory())
                .ownerMerchantId(category.getOwnerMerchantId())
                .version(category.getVersion())
                .build();
    }

    private String normalizeStatus(String status) {
        if (isNullOrBlank(status)) {
            return "ACTIVE";
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }
}
