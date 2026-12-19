package com.posadvance.platform.price.api.dto.response;

import java.time.OffsetDateTime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Một dòng lịch sử thay đổi chương trình khuyến mãi từ
 * promotion_change_audit (Đợt 5 Commit 2b): actor, WorkingContext,
 * snapshot trước/sau dạng JSON, reason, correlationId. FE hiển thị
 * nguyên văn, không tự suy trạng thái từ snapshot.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromotionHistoryResponse {

    private String auditId;
    private String merchantId;
    private String promotionId;
    /** CREATE/UPDATE/PUBLISH/CANCEL/CLONE/DELETE_DRAFT. */
    private String action;
    private String actorMembershipId;
    private String contextType;
    private String contextId;
    private String beforeSnapshot;
    private String afterSnapshot;
    private String reason;
    private String correlationId;
    private OffsetDateTime createdAt;
}
