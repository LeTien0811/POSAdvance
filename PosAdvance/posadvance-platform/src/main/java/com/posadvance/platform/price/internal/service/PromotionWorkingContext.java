package com.posadvance.platform.price.internal.service;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;

/**
 * Ma trận WorkingContext của Promotion (Đợt 5 Commit 2b, kế hoạch
 * Mục 5.2), theo khuôn PricingWorkingContext/Category: cấp đang
 * chọn lấy từ header X-Context-Type/Id đã xác thực qua
 * {@link WorkspaceContextHeaders} (kế thừa cấp cha, đích ngoài nhánh
 * 403), là nguồn sự thật duy nhất về tenant — không tin
 * merchantId/storeId/groupId client tự khai trong query/body ngoài
 * vai trò bộ lọc Chuỗi con ở cấp Hệ Thống. Thiếu cả hai header thì
 * mặc định cấp thành viên gốc cho client cũ.
 *
 * <ul>
 *   <li>GROUP (Hệ Thống Kinh Doanh): chỉ xem, lọc Chuỗi Kinh Doanh
 *       con thuộc Hệ Thống; chưa chọn Chuỗi con thì danh sách rỗng
 *       (số liệu hiện "—" ở FE); mọi ghi 403.</li>
 *   <li>MERCHANT (Chuỗi Kinh Doanh): quản trị chương trình của
 *       Chuỗi mình và các Điểm Kinh Doanh thuộc mình; Chuỗi
 *       anh em/Điểm ngoài Chuỗi 404 anti-enumeration ở service.</li>
 *   <li>STORE (Điểm Kinh Doanh): chỉ đọc chương trình áp cho chính
 *       Điểm mình (phạm vi Chuỗi hoặc phạm vi Điểm chứa Điểm này);
 *       mọi ghi 403.</li>
 * </ul>
 */
record PromotionWorkingContext(
        String type,
        String contextId,
        String merchantId,
        String groupId,
        String storeId,
        String membershipId) {

    static final String GROUP = "GROUP";
    static final String MERCHANT = "MERCHANT";
    static final String STORE = "STORE";

    static PromotionWorkingContext resolve(CurrentActorContext actor, String contextType,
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
                yield new PromotionWorkingContext(GROUP, resolved.groupId(),
                        trimToNull(resolved.merchantId()), resolved.groupId(),
                        trimToNull(resolved.storeId()), actor.membershipId());
            }
            case STORE -> {
                if (isBlank(resolved.merchantId()) || isBlank(resolved.storeId())) {
                    throw denied();
                }
                yield new PromotionWorkingContext(STORE, resolved.storeId(),
                        resolved.merchantId(), trimToNull(resolved.groupId()),
                        resolved.storeId(), actor.membershipId());
            }
            case MERCHANT -> {
                if (isBlank(resolved.merchantId())) {
                    throw denied();
                }
                yield new PromotionWorkingContext(MERCHANT, resolved.merchantId(),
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

    /** Chặn ghi ngoài Chuỗi Kinh Doanh: thấy nhưng cấm thao tác 403. */
    void requireWritable() {
        if (isGroup()) {
            throw new BusinessException(
                    "Đang ở Hệ Thống Kinh Doanh (chỉ đọc); chuyển sang "
                            + "Chuỗi Kinh Doanh tương ứng để thay đổi chương trình khuyến mãi.",
                    HttpStatus.FORBIDDEN, "PROMOTION_CONTEXT_READ_ONLY");
        }
        if (isStore()) {
            throw new BusinessException(
                    "Đang ở Điểm Kinh Doanh (chỉ đọc); chuyển sang "
                            + "Chuỗi Kinh Doanh để thay đổi chương trình khuyến mãi.",
                    HttpStatus.FORBIDDEN, "PROMOTION_CONTEXT_READ_ONLY");
        }
    }

    /** Lý do khóa ghi hiển thị trên DTO, null khi ghi được theo cấp. */
    String disabledReason() {
        if (isGroup()) {
            return "Hệ Thống Kinh Doanh chỉ đọc; chuyển sang Chuỗi Kinh Doanh "
                    + "để thay đổi chương trình khuyến mãi.";
        }
        if (isStore()) {
            return "Điểm Kinh Doanh chỉ đọc; chuyển sang Chuỗi Kinh Doanh "
                    + "để thay đổi chương trình khuyến mãi.";
        }
        return null;
    }

    private static BusinessException denied() {
        return new BusinessException(
                "Không có quyền truy cập chương trình khuyến mãi trong ngữ cảnh này.",
                HttpStatus.FORBIDDEN, "PROMOTION_ACCESS_DENIED");
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
