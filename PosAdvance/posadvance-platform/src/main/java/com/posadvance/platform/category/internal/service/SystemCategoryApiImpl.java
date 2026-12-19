package com.posadvance.platform.category.internal.service;

import java.util.Locale;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.category.api.SystemCategoryApi;
import com.posadvance.platform.category.api.dto.SystemCategoryReplacementPreview;
import com.posadvance.platform.category.api.dto.SystemCategoryReplacementRequest;
import com.posadvance.platform.category.api.dto.SystemCategoryReplacementResult;
import com.posadvance.platform.category.api.dto.SystemCategoryResponse;
import com.posadvance.platform.category.api.dto.SystemCategoryStatusRequest;
import com.posadvance.platform.category.api.dto.SystemCategoryUpsertRequest;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;

import lombok.RequiredArgsConstructor;

/**
 * CRUD Category SYSTEM (Commit 3/7, 2b Category đợt 1, mục 4/6.3).
 * Actor miền SYSTEM đã được provider xác minh (SystemMembership ACTIVE
 * + Keycloak Role "System"); permission SYSTEM_CATEGORY_READ/MANAGE
 * song song SYSTEM_CATEGORY_MANAGEMENT chốt ở @RequirePermission trên
 * controller, service chốt lại actor SYSTEM fail-closed. Không xem/sửa
 * Category riêng của Merchant (404 anti-enumeration). Mọi mutation khóa
 * FOR UPDATE, kiểm tra expectedVersion, ghi category_change_audit cùng
 * transaction.
 */
@Service
@RequiredArgsConstructor
public class SystemCategoryApiImpl implements SystemCategoryApi {

    private final CategoryRepository categoryRepository;
    private final CurrentActorContextProvider actorProvider;
    private final ProductCategoryDependencyApi productCategoryDependencyApi;
    private final CategoryAuditWriter auditWriter;

    @Override
    @Transactional(readOnly = true)
    public Page<SystemCategoryResponse> search(String keyword, String status, Pageable pageable) {
        requireSystemActor();
        String normalizedStatus = normalizeStatusFilter(status);
        String normalizedKeyword = keyword == null || keyword.isBlank()
                ? null
                : keyword.trim().toLowerCase(Locale.ROOT);
        return categoryRepository.searchForSystem(normalizedKeyword, normalizedStatus, pageable)
                .map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public SystemCategoryResponse detail(String categoryId) {
        requireSystemActor();
        return toResponse(requireSystemCategory(categoryId));
    }

    @Override
    @Transactional
    public SystemCategoryResponse create(SystemCategoryUpsertRequest request) {
        CurrentActorContext actor = requireSystemActor();
        if (request == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String code = trimToNull(request.code());
        String name = trimToNull(request.name());
        if (code == null || name == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // Mã SYSTEM bắt buộc tiền tố SYS_ sau trim, không phân biệt
        // hoa/thường; thiếu là 400 (mục 4.1). Dữ liệu cũ không SYS_
        // không tự đổi mã, chỉ chặn tạo mới.
        if (!code.toUpperCase(Locale.ROOT).startsWith("SYS_")) {
            throw new BusinessException(
                    "CATEGORY_CODE_SYS_PREFIX_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        validateMetadata(name, request.activityCode(), code);
        if (categoryRepository.existsByCodeIgnoreCaseAndInitialCategoryTrue(code)) {
            throw new BusinessException(
                    "CATEGORY_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        Category saved;
        try {
            // Partial unique lower(code) WHERE initial_category=true
            // (V5_137) là chốt race: flush ngay, vi phạm map 409, không
            // lộ tổ chức sở hữu mã, không 500.
            saved = categoryRepository.saveAndFlush(Category.builder()
                    .code(code)
                    .activityCode(trimToNull(request.activityCode()))
                    .name(name)
                    .description(trimToNull(request.description()))
                    .status("ACTIVE")
                    .sortOrder(request.sortOrder() != null ? request.sortOrder() : 0)
                    .initialCategory(true)
                    .ownerMerchantId(null)
                    .build());
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(
                    "CATEGORY_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        auditWriter.write(actor.membershipId(), "SYSTEM", "SYSTEM", null,
                "CREATE", null, saved, null, null, null);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public SystemCategoryResponse update(String categoryId, SystemCategoryUpsertRequest request) {
        CurrentActorContext actor = requireSystemActor();
        if (request == null || categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // Thứ tự khóa toàn cục mục 4.4: Category FOR UPDATE trước, rồi
        // mới kiểm tra expectedVersion trên trạng thái đã khóa.
        Category category = lockSystemCategory(categoryId);
        requireExpectedVersion(request.expectedVersion(), category);
        // Mã bất biến sau tạo; gửi mã khác (không phân biệt hoa/thường)
        // là 400, gửi trùng hoặc bỏ trống thì giữ nguyên.
        String requestedCode = trimToNull(request.code());
        if (requestedCode != null && !requestedCode.equalsIgnoreCase(category.getCode())) {
            throw new BusinessException("CATEGORY_CODE_IMMUTABLE", HttpStatus.BAD_REQUEST);
        }
        Category before = copyOf(category);
        if (request.name() != null) {
            String name = trimToNull(request.name());
            if (name == null) {
                throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
            }
            validateMetadata(name, request.activityCode(), null);
            category.setName(name);
        } else {
            validateMetadata(category.getName(), request.activityCode(), null);
        }
        // null = giữ nguyên; chuỗi rỗng = xóa trắng (activityCode chỉ
        // phân nhóm/hiển thị, trim + giới hạn độ dài, mục 4.1).
        if (request.activityCode() != null) {
            category.setActivityCode(trimToNull(request.activityCode()));
        }
        if (request.description() != null) {
            category.setDescription(trimToNull(request.description()));
        }
        if (request.sortOrder() != null) {
            category.setSortOrder(request.sortOrder());
        }
        Category saved = categoryRepository.saveAndFlush(category);
        auditWriter.write(actor.membershipId(), "SYSTEM", "SYSTEM", null,
                "UPDATE", before, saved, null, null, null);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public SystemCategoryResponse changeStatus(String categoryId,
                                               SystemCategoryStatusRequest request) {
        CurrentActorContext actor = requireSystemActor();
        if (request == null || categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String targetStatus = normalizeStatusFilter(request.status());
        if (targetStatus == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String reason = requireReason(request.reason());
        Category category = lockSystemCategory(categoryId);
        requireExpectedVersion(request.expectedVersion(), category);
        if (targetStatus.equals(category.getStatus())) {
            // Đã ở trạng thái đích: idempotent, không bump version,
            // không ghi audit cho mutation không xảy ra.
            return toResponse(category);
        }
        if ("INACTIVE".equals(targetStatus)) {
            // Đếm lại phụ thuộc sau khi giữ FOR UPDATE: đường gắn
            // Product giữ FOR SHARE nên không chen giữa đếm và ngưng.
            // Chỉ số tổng hợp theo loại, không lộ Merchant/Product.
            // Phase 1: còn bất kỳ phụ thuộc nào (kể cả Product đã ngưng
            // hay mẫu chưa công bố) cũng phải đi đường thay thế, không
            // để phụ thuộc trỏ vào danh mục đã ngưng.
            var dependencies = productCategoryDependencyApi
                    .previewSystemCategoryDependencies(category.getCategoryId());
            if (dependencies.totalCount() > 0) {
                throw new BusinessException(
                        "CATEGORY_HAS_ACTIVE_DEPENDENCIES", HttpStatus.CONFLICT,
                        "CATEGORY_HAS_ACTIVE_DEPENDENCIES",
                        Map.of(
                                "activeProductCount", dependencies.activeProductCount(),
                                "inactiveProductCount", dependencies.inactiveProductCount(),
                                "publishedTemplateCount", dependencies.publishedTemplateCount(),
                                "otherTemplateCount", dependencies.otherTemplateCount(),
                                "totalCount", dependencies.totalCount()));
            }
        }
        Category before = copyOf(category);
        category.setStatus(targetStatus);
        Category saved = categoryRepository.saveAndFlush(category);
        auditWriter.write(actor.membershipId(), "SYSTEM", "SYSTEM", null,
                "STATUS_CHANGE", before, saved, null, null, reason);
        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public SystemCategoryReplacementPreview previewReplacement(String categoryId) {
        requireSystemActor();
        Category category = requireSystemCategory(categoryId);
        var dependencies = productCategoryDependencyApi
                .previewSystemCategoryDependencies(category.getCategoryId());
        return new SystemCategoryReplacementPreview(
                category.getCategoryId(),
                dependencies.activeProductCount(),
                dependencies.inactiveProductCount(),
                dependencies.publishedTemplateCount(),
                dependencies.otherTemplateCount(),
                dependencies.totalCount(),
                dependencies.totalCount() > 0);
    }

    @Override
    @Transactional
    public SystemCategoryReplacementResult replaceAndInactivate(
            String categoryId, SystemCategoryReplacementRequest request) {
        CurrentActorContext actor = requireSystemActor();
        if (request == null || categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String reason = requireReason(request.reason());
        String sourceId = categoryId.trim();
        String replacementId = trimToNull(request.replacementCategoryId());
        if (sourceId.equals(replacementId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // Thứ tự khóa toàn cục: Category nguồn/đích FOR UPDATE theo
        // categoryId tăng dần -> expectedVersion -> Product tăng dần ->
        // assignment -> template (trong contract Product).
        Category category;
        Category replacement = null;
        if (replacementId == null) {
            category = lockSystemCategory(sourceId);
        } else if (sourceId.compareTo(replacementId) < 0) {
            category = lockSystemCategory(sourceId);
            replacement = lockSystemCategory(replacementId);
        } else {
            replacement = lockSystemCategory(replacementId);
            category = lockSystemCategory(sourceId);
        }
        requireExpectedVersion(request.expectedVersion(), category);
        if (!"ACTIVE".equals(category.getStatus())) {
            throw new BusinessException(
                    "CATEGORY_ALREADY_INACTIVE", HttpStatus.CONFLICT);
        }
        if (replacement != null && !"ACTIVE".equals(replacement.getStatus())) {
            throw new BusinessException("CATEGORY_INACTIVE", HttpStatus.BAD_REQUEST);
        }
        // Đếm lại sau khi giữ FOR UPDATE: đường gắn phụ thuộc giữ
        // FOR SHARE nên số này là số sẽ chuyển thật.
        var dependencies = productCategoryDependencyApi
                .previewSystemCategoryDependencies(sourceId);
        if (dependencies.totalCount() > 0 && replacement == null) {
            throw new BusinessException(
                    "Chọn danh mục hệ thống thay thế đang hoạt động trước khi "
                            + "ngưng danh mục này.",
                    HttpStatus.BAD_REQUEST, "CATEGORY_REPLACEMENT_REQUIRED");
        }
        Category before = copyOf(category);
        int movedProducts = 0;
        int movedTemplates = 0;
        if (replacement != null && dependencies.totalCount() > 0) {
            var moved = productCategoryDependencyApi
                    .reassignSystemCategoryDependencies(sourceId, replacementId);
            movedProducts = moved.movedProductCount();
            movedTemplates = moved.movedTemplateCount();
            // Đếm lại trước khi ngưng: không còn phụ thuộc nào trỏ vào
            // nguồn, nếu không rollback toàn bộ transaction.
            var remaining = productCategoryDependencyApi
                    .previewSystemCategoryDependencies(sourceId);
            if (remaining.totalCount() > 0) {
                throw new BusinessException(
                        "CATEGORY_REPLACEMENT_INCOMPLETE", HttpStatus.CONFLICT);
            }
        }
        category.setStatus("INACTIVE");
        Category saved = categoryRepository.saveAndFlush(category);
        auditWriter.write(actor.membershipId(), "SYSTEM", "SYSTEM", null,
                "REPLACE_AND_INACTIVATE", before, saved,
                replacementId, movedProducts, movedTemplates, reason);
        return new SystemCategoryReplacementResult(
                toResponse(saved), movedProducts, movedTemplates);
    }

    /** Reason System Portal bắt buộc 1..500 sau trim (mục 4.4). */
    private String requireReason(String rawReason) {
        String reason = rawReason == null ? null : rawReason.trim();
        if (reason == null || reason.isEmpty()) {
            throw new BusinessException("CATEGORY_REASON_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (reason.length() > 500) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return reason;
    }

    private CurrentActorContext requireSystemActor() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null
                || actor.membershipDomain() != MembershipDomain.SYSTEM
                || !"SYSTEM".equals(actor.membershipScope())
                || actor.membershipId() == null || actor.membershipId().isBlank()) {
            // Customer (kể cả có quyền Category Merchant) không qua
            // đường System; đọc SYSTEM qua danh sách WorkingContext.
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private Category requireSystemCategory(String categoryId) {
        if (categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        Category category = categoryRepository.findByCategoryId(categoryId.trim())
                .orElseThrow(() -> new BusinessException(
                        "CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!category.isInitialCategory()) {
            // Không xem Category riêng của Merchant, không lộ tồn tại.
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return category;
    }

    private Category lockSystemCategory(String categoryId) {
        Category category = categoryRepository.findByCategoryIdForUpdate(categoryId.trim())
                .orElseThrow(() -> new BusinessException(
                        "CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!category.isInitialCategory()) {
            throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return category;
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

    private void validateMetadata(String name, String activityCode, String code) {
        if (name == null || name.length() > 120
                || (code != null && code.length() > 64)
                || (activityCode != null && activityCode.trim().length() > 50)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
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

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private SystemCategoryResponse toResponse(Category category) {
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
