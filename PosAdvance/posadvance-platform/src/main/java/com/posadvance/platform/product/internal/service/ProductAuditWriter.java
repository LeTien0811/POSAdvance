package com.posadvance.platform.product.internal.service;

import java.util.Map;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.entity.ProductChangeAudit;
import com.posadvance.platform.product.internal.repository.ProductChangeAuditRepository;

import lombok.RequiredArgsConstructor;

/**
 * Ghi product_change_audit cung transaction cua caller (Dot 3B Commit
 * 2b System Product; Commit 2c tai dung cho luong Customer). Snapshot
 * chi metadata cua chinh Product + categoryId; mau SYSTEM khong kem
 * merchantId/tenant nao.
 */
@Component
@RequiredArgsConstructor
public class ProductAuditWriter {

    private final ProductChangeAuditRepository auditRepository;

    public void write(String actorMembershipId, String actorDomain,
            String contextType, String contextId, String merchantId,
            String action, Product before, String beforeCategoryId,
            Product after, String afterCategoryId, String reason) {
        Product subject = after != null ? after : before;
        auditRepository.save(ProductChangeAudit.builder()
                .auditId(UUID.randomUUID().toString())
                .productId(subject.getProductId())
                .merchantId(merchantId)
                .actorMembershipId(actorMembershipId)
                .actorDomain(actorDomain)
                .contextType(contextType)
                .contextId(contextId)
                .action(action)
                .reason(reason)
                .beforeState(snapshot(before, beforeCategoryId))
                .afterState(snapshot(after, afterCategoryId))
                .correlationId(correlationId())
                .build());
    }

    /** Ban co chi tiet bo sung (SKU/barcode/don vi/store setting) gop vao snapshot. */
    public void write(String actorMembershipId, String actorDomain,
            String contextType, String contextId, String merchantId,
            String action, Product before, String beforeCategoryId,
            Product after, String afterCategoryId, String reason,
            Map<String, Object> beforeDetail, Map<String, Object> afterDetail) {
        Product subject = after != null ? after : before;
        auditRepository.save(ProductChangeAudit.builder()
                .auditId(UUID.randomUUID().toString())
                .productId(subject.getProductId())
                .merchantId(merchantId)
                .actorMembershipId(actorMembershipId)
                .actorDomain(actorDomain)
                .contextType(contextType)
                .contextId(contextId)
                .action(action)
                .reason(reason)
                .beforeState(merge(snapshot(before, beforeCategoryId), beforeDetail))
                .afterState(merge(snapshot(after, afterCategoryId), afterDetail))
                .correlationId(correlationId())
                .build());
    }

    private String merge(String snapshot, Map<String, Object> detail) {
        if (detail == null || detail.isEmpty()) {
            return snapshot;
        }
        StringBuilder json = new StringBuilder(
                snapshot.substring(0, snapshot.length() - 1));
        detail.forEach((field, value) -> {
            if (value instanceof Number || value instanceof Boolean) {
                appendRaw(json, field, value);
            } else {
                appendText(json, field, value == null ? null : value.toString());
            }
        });
        return json.append('}').toString();
    }

    private String correlationId() {
        String value = MDC.get("correlationId");
        return value != null && !value.isBlank() ? value.trim() : null;
    }

    private String snapshot(Product product, String categoryId) {
        if (product == null) {
            return "{}";
        }
        StringBuilder json = new StringBuilder("{");
        appendText(json, "productId", product.getProductId());
        appendRaw(json, "initialProduct", product.getInitialProduct());
        appendText(json, "templateCode", product.getTemplateCode());
        appendText(json, "name", product.getName());
        appendText(json, "description", product.getDescription());
        appendText(json, "businessActivityCode", product.getBusinessActivityCode());
        appendText(json, "imageUrl", product.getImageUrl());
        appendText(json, "categoryId", categoryId);
        appendText(json, "baseUomCode", product.getBaseUomCode());
        appendText(json, "vatClassificationCode", product.getVatClassificationCode());
        appendText(json, "productKind", product.getProductKind());
        appendText(json, "status", product.getStatus());
        appendRaw(json, "version", product.getVersion());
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
