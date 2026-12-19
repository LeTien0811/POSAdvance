package com.posadvance.platform.price.internal.service;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.internal.entity.PromotionChangeAudit;
import com.posadvance.platform.price.internal.repository.PromotionChangeAuditRepository;

import lombok.RequiredArgsConstructor;

/**
 * Ghi promotion_change_audit cùng transaction với thay đổi chương
 * trình khuyến mãi (Đợt 5 Commit 2b): mọi
 * CREATE/UPDATE/PUBLISH/CANCEL/CLONE/DELETE_DRAFT đều có actor,
 * WorkingContext, snapshot trước/sau, reason, correlationId. Bảng
 * append-only (trigger DB chặn UPDATE/DELETE, V5_147); snapshot do
 * caller dựng, không chứa dữ liệu của Chuỗi Kinh Doanh khác.
 */
@Component
@RequiredArgsConstructor
public class PromotionAuditWriter {

    private final PromotionChangeAuditRepository auditRepository;

    public void record(String merchantId, String promotionId, String action,
            String actorMembershipId, PromotionWorkingContext context,
            String beforeSnapshot, String afterSnapshot, String reason,
            String correlationId) {
        if (reason != null && reason.length() > 500) {
            throw new BusinessException("Lý do tối đa 500 ký tự.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_REASON_INVALID");
        }
        auditRepository.save(PromotionChangeAudit.builder()
                .auditId(UUID.randomUUID().toString())
                .merchantId(merchantId)
                .promotionId(promotionId)
                .action(action)
                .actorMembershipId(actorMembershipId)
                .contextType(context == null ? null : context.type())
                .contextId(context == null ? null : context.contextId())
                .beforeSnapshot(beforeSnapshot)
                .afterSnapshot(afterSnapshot)
                .reason(reason)
                .correlationId(correlationId != null && !correlationId.isBlank()
                        ? correlationId : UUID.randomUUID().toString())
                .build());
    }
}
