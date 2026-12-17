package com.posadvance.platform.product.api.dto;

/** Mẫu sản phẩm tham chiếu hiển thị cho Merchant chọn adopt. */
public record ProductTemplateDto(
        String templateId,
        String templateCode,
        String name,
        String categoryId,
        String defaultTaxProfileCode,
        String imageUrl,
        String status,
        String businessActivityCode) {
}
