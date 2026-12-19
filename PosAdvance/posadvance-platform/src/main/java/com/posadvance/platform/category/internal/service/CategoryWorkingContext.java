package com.posadvance.platform.category.internal.service;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.enums.ScopeEnum;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;

/**
 * Ma trận WorkingContext của Category Customer (Commit 4/7, 2c
 * Category đợt 1, mục 4.2 kế hoạch).
 *
 * <p>Nguồn sự thật là context đã xác thực trong
 * {@link CurrentActorContext}: {@code membershipScope} chính là
 * workingScope (GROUP/MERCHANT/STORE) mà MemberContextApi phân giải
 * từ WorkingContext thật, kèm {@code groupId}/{@code merchantId}/
 * {@code storeId} tương ứng đã kiểm tra ownership. Không tin
 * merchantId/groupId/storeId client tự khai trong query/body: tham số
 * lọc Merchant con ở GROUP chỉ là bộ lọc và luôn được validate thuộc
 * Group qua OrganizationBranchApi trước khi dùng.</p>
 *
 * <ul>
 *   <li>GROUP: chỉ đọc. Thấy SYSTEM ACTIVE + Category riêng của
 *       Merchant con thuộc Group (lọc theo Merchant con).</li>
 *   <li>MERCHANT: ghi. Thấy SYSTEM ACTIVE + Category riêng của chính
 *       Merchant (ACTIVE + INACTIVE).</li>
 *   <li>STORE: chỉ đọc (DEC-CAT-05). Thấy SYSTEM ACTIVE + Category
 *       riêng ACTIVE của Merchant chủ quản.</li>
 * </ul>
 */
record CategoryWorkingContext(
        String type,
        String contextId,
        String merchantId,
        String groupId,
        String storeId,
        String membershipId) {

    static final String GROUP = "GROUP";
    static final String MERCHANT = "MERCHANT";
    static final String STORE = "STORE";

    static CategoryWorkingContext resolve(CurrentActorContext actor) {
        if (actor == null || isBlank(actor.membershipId())) {
            throw denied();
        }
        String scope = actor.membershipScope() == null
                ? null : actor.membershipScope().trim().toUpperCase(java.util.Locale.ROOT);
        String type;
        if (GROUP.equals(scope) || MERCHANT.equals(scope) || STORE.equals(scope)) {
            type = scope;
        } else if ("BUSINESS".equals(scope)) {
            // Scope doanh nghiệp độc lập cũ vận hành như MERCHANT.
            type = MERCHANT;
        } else if (actor.membershipDomain() == MembershipDomain.GROUP
                || actor.membershipDomain() == MembershipDomain.MERCHANT
                || actor.membershipDomain() == MembershipDomain.STORE) {
            type = actor.membershipDomain().name();
        } else {
            // SYSTEM và mọi context không xác định: không qua đường
            // Customer (System dùng /categories/system).
            throw denied();
        }
        return switch (type) {
            case GROUP -> {
                if (isBlank(actor.groupId())) {
                    throw denied();
                }
                yield new CategoryWorkingContext(type, actor.groupId(),
                        trimToNull(actor.merchantId()), actor.groupId(),
                        trimToNull(actor.storeId()), actor.membershipId());
            }
            case STORE -> {
                if (isBlank(actor.merchantId())) {
                    throw denied();
                }
                yield new CategoryWorkingContext(type,
                        isBlank(actor.storeId()) ? actor.merchantId() : actor.storeId(),
                        actor.merchantId(), trimToNull(actor.groupId()),
                        trimToNull(actor.storeId()), actor.membershipId());
            }
            default -> {
                if (isBlank(actor.merchantId())) {
                    throw denied();
                }
                yield new CategoryWorkingContext(type, actor.merchantId(),
                        actor.merchantId(), trimToNull(actor.groupId()),
                        trimToNull(actor.storeId()), actor.membershipId());
            }
        };
    }

    boolean isGroup() {
        return GROUP.equals(type);
    }

    boolean isMerchant() {
        return MERCHANT.equals(type);
    }

    boolean isStore() {
        return STORE.equals(type);
    }

    /**
     * Chặn ghi ngoài ngữ cảnh MERCHANT: nhìn thấy nhưng cấm thao tác
     * trả 403 kèm lý do tiếng Việt hướng dẫn chuyển ngữ cảnh (mục
     * 4.2/4.3), không phải 404.
     */
    void requireWritable() {
        if (isGroup()) {
            throw new BusinessException(
                    "Đang ở ngữ cảnh Nhóm (chỉ đọc); chuyển sang ngữ cảnh "
                            + "Doanh nghiệp của Merchant để thay đổi danh mục.",
                    HttpStatus.FORBIDDEN, "CATEGORY_CONTEXT_READ_ONLY");
        }
        if (isStore()) {
            throw new BusinessException(
                    "Đang ở ngữ cảnh Cửa hàng (chỉ đọc); chuyển sang ngữ cảnh "
                            + "Doanh nghiệp để thay đổi danh mục.",
                    HttpStatus.FORBIDDEN, "CATEGORY_CONTEXT_READ_ONLY");
        }
    }

    /** Lý do khóa thao tác ghi hiển thị trên DTO, null khi ghi được. */
    String disabledReasonFor(Category category) {
        if (isGroup()) {
            return "Ngữ cảnh Nhóm chỉ đọc; chuyển sang ngữ cảnh Doanh nghiệp để thay đổi.";
        }
        if (isStore()) {
            return "Ngữ cảnh Cửa hàng chỉ đọc; chuyển sang ngữ cảnh Doanh nghiệp để thay đổi.";
        }
        if (category.isInitialCategory()) {
            return "Danh mục hệ thống chỉ đọc; dùng Tùy chỉnh bản sao để tạo bản riêng.";
        }
        return null;
    }

    boolean editable(Category category) {
        return isMerchant() && !category.isInitialCategory()
                && merchantId.equals(category.getOwnerMerchantId());
    }

    boolean copyable(Category category) {
        return isMerchant() && category.isInitialCategory()
                && "ACTIVE".equals(category.getStatus());
    }

    CategoryResponse toResponse(Category category, Long productCount) {
        boolean editable = editable(category);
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
                .editable(editable)
                .copyable(copyable(category))
                .statusEditable(editable)
                .disabledReason(disabledReasonFor(category))
                .createdAt(category.getCreatedAt())
                .updatedAt(category.getUpdatedAt())
                .build();
    }

    private static BusinessException denied() {
        return new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
