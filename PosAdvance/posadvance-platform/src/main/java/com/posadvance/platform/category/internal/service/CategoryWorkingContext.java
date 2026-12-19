package com.posadvance.platform.category.internal.service;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.enums.ScopeEnum;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;

/**
 * Ma trận WorkingContext của Category Customer (Commit 4/7, 2c
 * Category đợt 1, mục 4.2 kế hoạch).
 *
 * <p>Nguồn sự thật là WorkingContext của tab đã xác thực qua header
 * {@code X-Context-Type}/{@code X-Context-Id} bằng
 * {@link WorkspaceContextHeaders} (kế thừa cấp cha DEC-QA-11: actor
 * GROUP xuống Chuỗi/Điểm con, actor MERCHANT xuống Điểm con; đích
 * ngoài nhánh bị 403 WORKSPACE_CONTEXT_REVOKED). {@code membershipScope}
 * trong {@link CurrentActorContext} là cấp thành viên gốc, KHÔNG phải
 * cấp đang chọn: GROUP_OWNER chuyển sang Chuỗi/Điểm vẫn mang
 * membershipScope GROUP, nên suy cấp từ membershipScope sẽ kẹt ở
 * GROUP và đòi lọc Merchant con (400) dù tab đã ở cấp dưới. Thiếu cả
 * hai header thì mặc định cấp thành viên gốc cho client cũ. Không tin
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

    /** Caller nội bộ không có header tab: mặc định cấp thành viên gốc. */
    static CategoryWorkingContext resolve(CurrentActorContext actor) {
        return resolve(actor, null, null, null);
    }

    /**
     * Phân giải cấp đang chọn của tab từ header đã xác thực; thiếu cả
     * hai header thì {@link WorkspaceContextHeaders} mặc định cấp
     * thành viên gốc (BUSINESS cũ vận hành như MERCHANT). SYSTEM
     * không qua đường Customer (System dùng /categories/system).
     */
    static CategoryWorkingContext resolve(CurrentActorContext actor, String contextType,
                                          String contextId, OrganizationBranchApi branches) {
        if (actor == null || isBlank(actor.membershipId())) {
            throw denied();
        }
        if (branches == null
                && ((contextType != null && !contextType.isBlank())
                    || (contextId != null && !contextId.isBlank()))) {
            // Có header đích mà không có API nhánh để đối chiếu thì
            // fail-closed, không tin đích client tự khai.
            throw denied();
        }
        var resolved = WorkspaceContextHeaders.resolve(actor, contextType, contextId, branches);
        return switch (resolved.contextType()) {
            case GROUP -> {
                if (isBlank(resolved.groupId())) {
                    throw denied();
                }
                yield new CategoryWorkingContext(GROUP, resolved.groupId(),
                        trimToNull(resolved.merchantId()), resolved.groupId(),
                        trimToNull(resolved.storeId()), actor.membershipId());
            }
            case STORE -> {
                if (isBlank(resolved.merchantId())) {
                    throw denied();
                }
                yield new CategoryWorkingContext(STORE,
                        isBlank(resolved.storeId()) ? resolved.merchantId() : resolved.storeId(),
                        resolved.merchantId(), trimToNull(resolved.groupId()),
                        trimToNull(resolved.storeId()), actor.membershipId());
            }
            case MERCHANT -> {
                if (isBlank(resolved.merchantId())) {
                    throw denied();
                }
                yield new CategoryWorkingContext(MERCHANT, resolved.merchantId(),
                        resolved.merchantId(), trimToNull(resolved.groupId()),
                        trimToNull(resolved.storeId()), actor.membershipId());
            }
            default -> throw denied();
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
                    "Đang ở Hệ Thống Kinh Doanh (chỉ đọc); chuyển sang "
                            + "Chuỗi Kinh Doanh tương ứng để thay đổi danh mục.",
                    HttpStatus.FORBIDDEN, "CATEGORY_CONTEXT_READ_ONLY");
        }
        if (isStore()) {
            throw new BusinessException(
                    "Đang ở Điểm Kinh Doanh (chỉ đọc); chuyển sang "
                            + "Chuỗi Kinh Doanh để thay đổi danh mục.",
                    HttpStatus.FORBIDDEN, "CATEGORY_CONTEXT_READ_ONLY");
        }
    }

    /** Lý do khóa thao tác ghi hiển thị trên DTO, null khi ghi được. */
    String disabledReasonFor(Category category) {
        if (isGroup()) {
            return "Hệ Thống Kinh Doanh chỉ đọc; chuyển sang Chuỗi Kinh Doanh để thay đổi.";
        }
        if (isStore()) {
            return "Điểm Kinh Doanh chỉ đọc; chuyển sang Chuỗi Kinh Doanh để thay đổi.";
        }
        if (category.isInitialCategory()) {
            return "Danh mục mẫu hệ thống chỉ đọc; dùng Sao chép để tạo danh mục riêng.";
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
