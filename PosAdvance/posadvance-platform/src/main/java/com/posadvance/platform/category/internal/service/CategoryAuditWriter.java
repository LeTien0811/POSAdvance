package com.posadvance.platform.category.internal.service;

import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.entity.CategoryChangeAudit;
import com.posadvance.platform.category.internal.repository.CategoryChangeAuditRepository;

import lombok.RequiredArgsConstructor;

/**
 * Ghi category_change_audit cùng transaction của caller (Commit 3/7,
 * 2b Category đợt 1; Commit 2c tái dùng cho luồng Customer).
 * Snapshot chỉ gồm metadata của chính Category, không tên
 * Merchant/Product của tenant nào.
 */
@Component
@RequiredArgsConstructor
class CategoryAuditWriter {

    private final CategoryChangeAuditRepository auditRepository;

    void write(String actorMembershipId, String actorDomain, String contextType,
               String contextId, String action, Category before, Category after,
               String replacementCategoryId, Integer movedProductCount, String reason) {
        write(actorMembershipId, actorDomain, contextType, contextId, action,
                before, after, replacementCategoryId, movedProductCount, null, reason);
    }

    void write(String actorMembershipId, String actorDomain, String contextType,
               String contextId, String action, Category before, Category after,
               String replacementCategoryId, Integer movedProductCount,
               Integer movedTemplateCount, String reason) {
        Category subject = after != null ? after : before;
        auditRepository.save(CategoryChangeAudit.builder()
                .auditId(UUID.randomUUID().toString())
                .actorMembershipId(actorMembershipId)
                .actorDomain(actorDomain)
                .contextType(contextType)
                .contextId(contextId)
                .action(action)
                .categoryId(subject.getCategoryId())
                .replacementCategoryId(replacementCategoryId)
                .movedProductCount(movedProductCount)
                .movedTemplateCount(movedTemplateCount)
                .reason(reason)
                .beforeState(snapshot(before))
                .afterState(snapshot(after))
                .correlationId(correlationId())
                .build());
    }

    private String correlationId() {
        String value = MDC.get("correlationId");
        return value != null && !value.isBlank() ? value.trim() : null;
    }

    private String snapshot(Category category) {
        if (category == null) {
            return "{}";
        }
        StringBuilder json = new StringBuilder("{");
        appendText(json, "categoryId", category.getCategoryId());
        appendText(json, "code", category.getCode());
        appendText(json, "name", category.getName());
        appendText(json, "description", category.getDescription());
        appendText(json, "activityCode", category.getActivityCode());
        appendText(json, "status", category.getStatus());
        appendRaw(json, "sortOrder", category.getSortOrder());
        appendRaw(json, "initialCategory", category.isInitialCategory());
        appendText(json, "ownerMerchantId", category.getOwnerMerchantId());
        appendRaw(json, "version", category.getVersion());
        return json.append('}').toString();
    }

    private void appendText(StringBuilder json, String field, String value) {
        separator(json);
        json.append('"').append(field).append("\":");
        if (value == null) {
            json.append("null");
        } else {
            json.append('"').append(escape(value)).append('"');
        }
    }

    private void appendRaw(StringBuilder json, String field, Object value) {
        separator(json);
        json.append('"').append(field).append("\":")
                .append(value == null ? "null" : value.toString());
    }

    private void separator(StringBuilder json) {
        if (json.length() > 1) {
            json.append(',');
        }
    }

    private String escape(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (char ch : value.toCharArray()) {
            switch (ch) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) ch));
                    } else {
                        escaped.append(ch);
                    }
                }
            }
        }
        return escaped.toString();
    }
}
