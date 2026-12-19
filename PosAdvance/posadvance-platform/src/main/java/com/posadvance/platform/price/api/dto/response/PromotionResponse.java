package com.posadvance.platform.price.api.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;

/**
 * Chương trình khuyến mãi trả cho FE (Đợt 5 Commit 2b): đủ items
 * kèm unitCode, phạm vi Điểm, cờ tập trung/căn cứ pháp lý, version
 * cho expectedVersion và cờ thao tác theo WorkingContext + quyền
 * (editable/publishable/cancellable/cloneable/deletable kèm
 * disabledReason tiếng Việt) để FE không tự suy. startsAt/endsAt
 * là giờ tường Asia/Ho_Chi_Minh như DTO hiện hữu; startsAtInstant/
 * endsAtInstant là mốc canonical TIMESTAMPTZ, khoảng hiệu lực nửa
 * mở [startsAt, endsAt).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromotionResponse {
    private String id;
    private String merchantId;
    private String name;
    private String description;
    private PromotionScopeType scopeType;
    private LocalDateTime startsAt;
    private LocalDateTime endsAt;
    private Instant startsAtInstant;
    private Instant endsAtInstant;
    private PromotionStatus status;
    private List<String> storeIds;
    /** Phạm vi Điểm kèm tên hiển thị (tên có thể null nếu ngoài nhánh đọc). */
    private List<StoreScope> stores;
    private List<PromotionItemResponse> items;
    private String createdByMembershipId;
    private String updatedByMembershipId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;

    @Builder.Default
    private PromotionConflictPolicy conflictPolicy = PromotionConflictPolicy.BEST_PRICE;

    @Builder.Default
    private Integer priority = 0;

    private String stackingGroup;
    private boolean concentratedProgram;
    private String legalReference;

    /** Ngân sách tối đa; null = không giới hạn. */
    private BigDecimal budgetAmount;
    /** Ngân sách đã claim; trả hàng không hoàn suất (Đợt 5). */
    private BigDecimal budgetClaimedAmount;

    /** Cờ thao tác theo WorkingContext + quyền + trạng thái. */
    private boolean editable;
    private boolean publishable;
    private boolean cancellable;
    private boolean cloneable;
    private boolean deletable;
    /** Lý do khóa sửa tổng quát; null khi editable. */
    private String disabledReason;
    /** Lý do khóa từng thao tác (editable/publishable/...), chỉ chứa thao tác bị khóa. */
    private Map<String, String> disabledReasons;

    /** Một Điểm Kinh Doanh trong phạm vi chương trình. */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StoreScope {
        private String storeId;
        private String storeName;
    }
}
